import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import { MediaTypes } from './mediaTypes';
import { CLIENT_CONFIG_FALLBACK } from './clientConfig';
import {
  useApiDiscoveryStore,
} from './apiDiscovery';
import { hrefToRelativeApiPath } from './uri';
import type { PriceMarketPosition } from '../components/ryden/car/CarCard';
import { filtersToApiParams } from '../features/browse/searchFilters';
import { RESERVATION_SORT_OPTIONS, urlReservationSortToApi } from '../features/reservations/reservationListSort';
import type { ReservationStatus } from '../features/reservations/types';

const OPENAPI_PATH = resolve(
  dirname(fileURLToPath(import.meta.url)),
  '../../../openapi.yaml',
);

function loadOpenApi(): string {
  return readFileSync(OPENAPI_PATH, 'utf8');
}

function enumValues(yaml: string, enumName: string): string[] {
  const multiline = new RegExp(
    `^    ${enumName}:\\s*\\r?\\n      type: string\\s*\\r?\\n      enum:\\s*\\r?\\n((?:        - .+\\r?\\n)+)`,
    'm',
  );
  const multilineMatch = yaml.match(multiline);
  if (multilineMatch) {
    return multilineMatch[1]
      .split(/\r?\n/)
      .map((line) => line.trim())
      .filter((line) => line.startsWith('- '))
      .map((line) => line.slice(2).trim());
  }

  const inline = new RegExp(
    `^    ${enumName}:\\s*\\r?\\n      type: string\\s*\\r?\\n      enum: \\[(.+?)\\]`,
    'm',
  );
  const inlineMatch = yaml.match(inline);
  if (inlineMatch) {
    return inlineMatch[1]
      .split(',')
      .map((value) => value.trim())
      .filter((value) => value.length > 0);
  }

  throw new Error(`Enum not found: ${enumName}`);
}

function schemaProperties(yaml: string, schemaName: string): string[] {
  const start = new RegExp(
    `^    ${schemaName}:\\s*\\r?\\n      type: object\\s*\\r?\\n(?:      (?!properties:).+\\r?\\n)*      properties:\\s*\\r?\\n`,
    'm',
  );
  const match = start.exec(yaml);
  if (!match) throw new Error(`Schema not found: ${schemaName}`);
  const tail = yaml.slice(match.index + match[0].length);
  const props: string[] = [];
  for (const line of tail.split(/\r?\n/)) {
    if (line.trim() === '') break;
    if (!line.startsWith('        ')) break;
    const name = line.match(/^        ([\w-]+):/)?.[1];
    if (name) props.push(name);
  }
  return props;
}

function openapiCarSearchQueryParams(yaml: string): string[] {
  const match = yaml.match(
    /  \/cars:\r?\n    get:[\s\S]*?      parameters:\r?\n([\s\S]*?)      responses:/,
  );
  if (!match) throw new Error('GET /cars parameters not found in openapi.yaml');
  const names: string[] = [];
  for (const entry of match[1].split(/\r?\n        - /)) {
    const name = entry.match(/^name: (\w+)/)?.[1];
    if (!name || entry.includes('in: header')) continue;
    names.push(name);
  }
  return names;
}

function vendorJsonMediaTypes(yaml: string): Set<string> {
  const mime = /application\/vnd\.paw\.[^\s"']+\+json/g;
  return new Set(
    (yaml.match(mime) ?? []).filter((t) => !t.includes('<entidad>')),
  );
}

/** They must match `ReservationStatus` in openapi.yaml. */
const FRONTEND_RESERVATION_STATUSES: ReservationStatus[] = [
  'pending',
  'accepted',
  'started',
  'cancelled',
  'cancelled_by_rider',
  'cancelled_by_owner',
  'cancelled_by_admin',
  'cancelled_due_to_missing_payment_proof',
  'finished',
];

/** Positions of the market badge: the same as PriceMarketPosition in openapi.yaml. */
const FRONTEND_PRICE_MARKET_POSITIONS: PriceMarketPosition[] = [
  'below_market',
  'at_market',
  'above_market',
];

describe('openapi.yaml contract (frontend)', () => {
  const yaml = loadOpenApi();

  it('testOpenApiVendorJsonTypesExistInClientMediaTypes', () => {
    // 1.Arrange
    const inSpec = vendorJsonMediaTypes(yaml);
    const clientValues = new Set(Object.values(MediaTypes));

    // 2.Act
    const missingInClient = [...inSpec].filter(
      (t) => !clientValues.has(t as (typeof MediaTypes)[keyof typeof MediaTypes]),
    );

    // 3.Assert
    expect(
      missingInClient,
      `openapi MIME types missing in client: ${missingInClient.join(', ')}`,
    ).toEqual([]);
  });

  it('testClientRestMediaTypesAreDeclaredInOpenApi', () => {
    // 1.Arrange
    const inSpec = vendorJsonMediaTypes(yaml);
    const clientTypes = Object.values(MediaTypes).filter((t) => t.endsWith('+json'));

    // 2.Act
    const missing = clientTypes.filter((t) => !inSpec.has(t));

    // 3.Assert
    expect(missing, `client MIME types missing in openapi: ${missing.join(', ')}`).toEqual([]);
  });

  it('testUsersCollectionDeclaresOnlyTheAdminRoster', () => {
    // 1.Arrange — GET /users is the admin list in the private view; there is no public lookup.
    const usersGetBlock =
      yaml.match(/^ {2}\/users:\r?\n {4}get:\r?\n([\s\S]*?)^ {4}post:/m)?.[1] ?? '';

    // 2.Act
    const declaresPrivateList =
      usersGetBlock.includes(MediaTypes.userPrivateList) &&
      usersGetBlock.includes('items: { $ref: "#/components/schemas/UserPrivateDto" }');
    const declaresPublicList = usersGetBlock.includes(`${MediaTypes.user}:`);

    // 3.Assert
    expect(usersGetBlock, 'GET /users missing in openapi.yaml').not.toBe('');
    expect(declaresPrivateList).toBe(true);
    expect(declaresPublicList).toBe(false);
  });

  it('testUsersCollectionAcceptsTheTwoCodeRequests', () => {
    // 1.Arrange — POST /users {email} asks for a reset or a verification code, by Content-Type.
    const usersPostBlock = yaml.match(/^ {2}\/users:\r?\n[\s\S]*?^ {4}post:\r?\n([\s\S]*?)^ {4}\w+:/m)?.[1] ?? '';

    // 2.Act
    const accepts = [MediaTypes.userPasswordReset, MediaTypes.userVerificationCode].every((type) =>
      usersPostBlock.includes(`${type}:`));

    // 3.Assert
    expect(accepts).toBe(true);
  });

  it('testReservationStatusMatchesOpenApi', () => {
    // 1.Arrange
    const specStatuses = enumValues(yaml, 'ReservationStatus');
    const frontendStatuses = [...FRONTEND_RESERVATION_STATUSES];

    // 2.Act
    frontendStatuses.sort();
    specStatuses.sort();

    // 3.Assert
    expect(frontendStatuses).toEqual(specStatuses);
  });

  it('testReservationSortsMatchOpenApi', () => {
    // 1.Arrange
    const reservations = yaml.slice(yaml.search(/^ {2}\/reservations:/m));
    const specSorts = reservations.match(/- name: sort\s+in: query\s+schema: \{ type: string, enum: \[(.+?)\]/)?.[1];

    // 2.Act
    const frontendSorts = RESERVATION_SORT_OPTIONS.map((option) => urlReservationSortToApi(option) ?? '');

    // 3.Assert
    expect(frontendSorts.sort()).toEqual(specSorts?.split(', ').sort());
  });

  it('testPriceMarketPositionMatchesOpenApi', () => {
    // 1.Arrange
    const specPositions = enumValues(yaml, 'PriceMarketPosition');
    const frontendPositions = [...FRONTEND_PRICE_MARKET_POSITIONS];

    // 2.Act
    frontendPositions.sort();
    specPositions.sort();

    // 3.Assert
    expect(frontendPositions).toEqual(specPositions);
  });

  it('testCarSummaryDtoShapeMatchesOpenApi', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'CarSummaryDto');
    const frontendShape = [
      'brandName',
      'modelName',
      'year',
      'status',
      'minimumRentalDays',
      'ratingAvg',
      'dayPrice',
      'priceMarketPosition',
      'links',
    ];

    // 2.Act
    frontendShape.sort();
    spec.sort();

    // 3.Assert
    expect(frontendShape).toEqual(spec);
  });

  it('testCarEarningsDtoShapeMatchesOpenApi', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'CarEarningsDto');
    const frontendShape = [
      'totalEarnings',
      'pendingEarnings',
      'totalDaysRented',
      'reservationsThisMonth',
      'totalReservations',
      'nextReservationDate',
      'reservationsByStatus',
      'links',
    ];

    // 2.Act
    frontendShape.sort();
    spec.sort();

    // 3.Assert
    expect(frontendShape).toEqual(spec);
  });

  it('testCarDtoShapeMatchesOpenApi', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'CarDto');
    const frontendShape = [
      'year',
      'powertrain',
      'transmission',
      'type',
      'status',
      'description',
      'minimumRentalDays',
      'ratingAvg',
      'brandName',
      'modelName',
      'hasInsurance',
      'createdAt',
      'links',
    ];

    // 2.Act
    frontendShape.sort();
    spec.sort();

    // 3.Assert
    expect(frontendShape).toEqual(spec);
  });

  it('testReservationSummaryDtoShapeMatchesOpenApi', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'ReservationSummaryDto');
    const frontendShape = [
      'startDate',
      'endDate',
      'status',
      'totalPrice',
      'paymentRefundRequired',
      'hasRefundReceipt',
      'links',
    ];

    // 2.Act
    frontendShape.sort();
    spec.sort();

    // 3.Assert
    expect(frontendShape).toEqual(spec);
  });

  it('testReservationDtoShapeMatchesOpenApi', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'ReservationDto');
    const frontendShape = [
      'startDate',
      'endDate',
      'status',
      'totalPrice',
      'carReturned',
      'carReturnedAt',
      'paymentProofDeadlineAt',
      'refundProofDeadlineAt',
      'paymentRefundRequired',
      'hasPaymentReceipt',
      'hasRefundReceipt',
      'createdAt',
      'links',
    ];

    // 2.Act
    frontendShape.sort();
    spec.sort();

    // 3.Assert
    expect(frontendShape).toEqual(spec);
  });

  it('testMessageDtoShapeMatchesOpenApi', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'MessageDto');
    const frontendShape = [
      'attachment',
      'body',
      'createdAt',
      'hasAttachment',
      'links',
      'seen',
    ];

    // 2.Act
    frontendShape.sort();
    spec.sort();

    // 3.Assert
    expect(frontendShape).toEqual(spec);
  });

  it('testErrorDtoShapeMatchesOpenApi', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'ErrorDto');
    const frontendShape = ['status', 'code', 'message'];

    // 2.Act
    frontendShape.sort();
    spec.sort();

    // 3.Assert
    expect(frontendShape).toEqual(spec);
  });

  it('testReservationCreateDtoRequiredFieldsMatchOpenApi', () => {
    // 1.Arrange
    const requiredBlock = yaml.match(
      /^    ReservationCreateDto:\s*\r?\n      type: object\s*\r?\n      required: \[(.+)\]/m,
    );

    // 2.Act
    const required = requiredBlock
      ? requiredBlock[1].split(',').map((s) => s.trim())
      : [];

    // 3.Assert
    expect(requiredBlock).not.toBeNull();
    expect(required).toEqual(['carUri', 'availabilityUri', 'startDate', 'endDate']);
  });

  it('testFiltersToApiParamsOnlyEmitOpenApiCarSearchQueryParams', () => {
    // 1.Arrange
    const specParams = new Set(openapiCarSearchQueryParams(yaml));
    const sample = filtersToApiParams(
      {
        q: 'corolla',
        category: ['sedan'],
        transmission: ['automatic'],
        powertrain: ['hybrid', 'gasoline'],
        priceMin: 10,
        priceMax: 50,
        priceMarket: ['below_market'],
        rating: ['4', '5'],
        neighborhoodIds: [7, 8],
        flexible: true,
        flexMonth: '2026-07',
        flexDays: 5,
        sort: 'price_asc',
      },
      [
        { name: 'Palermo', links: { self: 'http://localhost/webapp/api/neighborhoods/7' } },
        { name: 'Recoleta', links: { self: 'http://localhost/webapp/api/neighborhoods/8' } },
      ],
    );

    // 2.Act
    const unknown = Object.keys(sample).filter((key) => !specParams.has(key));

    // 3.Assert
    expect(unknown, `query params not in openapi GET /cars: ${unknown.join(', ')}`).toEqual([]);
  });

  it('testOpenApiDocumentsHypermediaAndCollectionSemantics', () => {
    // 1.Arrange
    const bookableFields = schemaProperties(yaml, 'BookableSegmentDto');
    const publicUserFields = schemaProperties(yaml, 'UserDto');

    // 2.Act
    const reviewCreateUsesReservationUri =
      yaml.includes('required: [reservationUri, rating]') &&
      yaml.includes('description: URN canónica de la reserva (`links.self`).');

    // 3.Assert
    expect(bookableFields).toContain('links');
    expect(bookableFields).not.toContain('neighborhoodId');
    expect(publicUserFields).toContain('about');
    expect(publicUserFields).not.toContain('licenseValidated');
    expect(publicUserFields).not.toContain('identityValidated');
    expect(publicUserFields).not.toContain('identityUploaded');
    expect(reviewCreateUsesReservationUri).toBe(true);
    expect(yaml).toContain('El catálogo admin se solicita con `status=all`.');
    expect(yaml).toContain('/neighborhoods/{id}:');
  });

  it('testRuntimeOptionalPathsDocumentedInOpenApi', () => {
    // 1.Arrange / 2.Act — paths the SPA only follows through links
    // 3.Assert
    expect(yaml).toContain('/cars/{id}/bookable-segments:');
    expect(yaml).toContain('/brands/{id}/models/{modelId}/price-insight:');
    expect(yaml).toContain(MediaTypes.bookableSegmentList);
    expect(yaml).toContain(MediaTypes.userContact);
    expect(yaml).toContain(MediaTypes.priceMarketInsight);
  });

  it('testClientConfigFallbackKeysMatchOpenApiSchema', () => {
    // 1.Arrange
    const topLevel = schemaProperties(yaml, 'ClientConfig');
    // Hypermedia `links` is runtime-only; the SPA fallback mirrors policy fields, not HATEOAS.
    const policyTopLevel = topLevel.filter((k) => k !== 'links');
    const carKeys = [
      'brandMinLength',
      'brandMaxLength',
      'modelMaxLength',
      'plateMinLength',
      'plateMaxLength',
      'descriptionMaxLength',
      'yearMin',
      'galleryMaxItems',
    ];
    const uploadKeys = [
      'maxImageMegabytes',
      'maxCarGalleryVideoMegabytes',
      'maxProfileDocumentMegabytes',
      'maxPaymentReceiptMegabytes',
    ];
    const moneyKeys = ['currency', 'formatLocale'];
    const userKeys = [
      'displayNamePartMaxLength',
      'profileAboutMaxLength',
      'registrationPasswordMinLength',
      'registrationPasswordMaxLength',
      'registrationEmailMaxLength',
      'profilePhoneMaxLength',
      'otpCodeTtlMinutes',
    ];
    const chatKeys = ['maxAttachmentMegabytes', 'messageMaxLength', 'historyPageSize', 'graceDaysAfterFinished'];
    const reviewKeys = ['commentMaxLength', 'autoSkipDays'];
    const listingKeys = [
      'pricePerDayMin',
      'addressStreetMaxLength',
      'addressNumberMaxLength',
      'pricePerDayIntegerDigits',
      'pricePerDayFractionDigits',
    ];

    const paginationKeys = ['defaultPageSize'];

    // 2.Act / 3.Assert
    expect(topLevel).toContain('links');
    expect(Object.keys(CLIENT_CONFIG_FALLBACK).sort()).toEqual(policyTopLevel.sort());
    expect(Object.keys(CLIENT_CONFIG_FALLBACK.car).sort()).toEqual(carKeys.sort());
    expect(Object.keys(CLIENT_CONFIG_FALLBACK.upload).sort()).toEqual(uploadKeys.sort());
    expect(Object.keys(CLIENT_CONFIG_FALLBACK.money).sort()).toEqual(moneyKeys.sort());
    expect(Object.keys(CLIENT_CONFIG_FALLBACK.user).sort()).toEqual(userKeys.sort());
    expect(Object.keys(CLIENT_CONFIG_FALLBACK.chat).sort()).toEqual(chatKeys.sort());
    expect(Object.keys(CLIENT_CONFIG_FALLBACK.review).sort()).toEqual(reviewKeys.sort());
    expect(Object.keys(CLIENT_CONFIG_FALLBACK.listing).sort()).toEqual(listingKeys.sort());
    expect(Object.keys(CLIENT_CONFIG_FALLBACK.pagination).sort()).toEqual(paginationKeys);
  });

  it('testApiIndexSchemaPropertiesMatchFrontendDiscoveryDto', () => {
    // 1.Arrange
    const specProps = schemaProperties(yaml, 'ApiIndex').sort();

    // 2.Act
    const clientShape = ['links', 'resources'].sort();

    // 3.Assert
    expect(clientShape).toEqual(specProps);
  });

  it('testApiIndexResourceDescriptorSchemaMatchesFrontendType', () => {
    // 1.Arrange
    const specProps = schemaProperties(yaml, 'ApiIndexResourceDescriptor').sort();

    // 2.Act
    const clientShape = [
      'accepts', 'formParts', 'href', 'hrefTemplate', 'itemQueryParams', 'itemRepresentations', 'itemTemplate',
      'queryParams', 'representations',
    ].sort();

    // 3.Assert
    expect(clientShape).toEqual(specProps);
  });

  it('testUserPrivateDtoSchemaCoversProfileUserDtoPrivateFields', () => {
    // 1.Arrange
    const specProps = new Set(schemaProperties(yaml, 'UserPrivateDto'));
    const profilePrivateFields = [
      'forename',
      'surname',
      'email',
      'phoneNumber',
      'birthDate',
      'about',
      'cbu',
      'memberSince',
      'latestLocale',
      'emailVerified',
      'licenseValidated',
      'identityValidated',
      'licenseUploaded',
      'identityUploaded',
      'hasProfilePicture',
      'blocked',
      'blockReason',
      'overdueRefundProofCount',
      'deleted',
      'role',
      'ratingAsRider',
      'ratingAsOwner',
      'links',
    ];

    // 2.Act
    const missing = profilePrivateFields.filter((field) => !specProps.has(field));

    // 3.Assert
    expect(missing, `UserPrivateDto missing in openapi: ${missing.join(', ')}`).toEqual([]);
  });

  it('testPublicUserDtoSchemaDocumentsDeleted', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'UserDto');

    // 2.Act
    const hasDeleted = spec.includes('deleted');

    // 3.Assert
    expect(hasDeleted).toBe(true);
  });

  it('testUserContactDtoShapeMatchesOpenApi', () => {
    // 1.Arrange
    const spec = schemaProperties(yaml, 'UserContactDto');
    const frontendShape = [
      'forename',
      'surname',
      'email',
      'phoneNumber',
      'cbu',
      'licenseValidated',
      'identityValidated',
      'deleted',
      'hasProfilePicture',
      'links',
    ];

    // 2.Act
    frontendShape.sort();
    spec.sort();

    // 3.Assert
    expect(frontendShape).toEqual(spec);
  });

  it('testUserContactEmailIsNullable', () => {
    // 1.Arrange
    const schema = yaml.match(/^    UserContactDto:\r?\n([\s\S]*?)\r?\n\r?\n/m)?.[1] ?? '';

    // 2.Act
    const emailLine = schema.split(/\r?\n/).find((line) => line.startsWith('        email:')) ?? '';

    // 3.Assert
    expect(emailLine).toContain('nullable: true');
  });

  it('testUserDeleteDocumentsDeletionConflict', () => {
    // 1.Arrange
    const operation =
      yaml.match(/^  \/users\/\{id\}:\r?\n[\s\S]*?^    delete:\r?\n([\s\S]*?)(?=^  [/#])/m)?.[1] ?? '';

    // 2.Act
    const statuses = [...operation.matchAll(/^        "(\d{3})":/gm)].map((m) => m[1]);

    // 3.Assert
    expect(statuses).toEqual(expect.arrayContaining(['204', '409']));
  });

  it('testTooManyRequestsCarriesRetryAfter', () => {
    // 1.Arrange
    const response = yaml.match(/^    TooManyRequests:\r?\n([\s\S]*?)(?=^    \S)/m)?.[1] ?? '';

    // 2.Act / 3.Assert
    expect(response).toContain('Retry-After: { $ref: "#/components/headers/Retry-After" }');
  });

  it('testApiDiscoveryCollectionPathRequiresIndexHref', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({
      ready: false,
      index: null,
    });

    // 2.Act / 3.Assert
    expect(() => useApiDiscoveryStore.getState().collectionPath('cars')).toThrow(
      'api.discovery.missingCollection:cars',
    );
  });

  it('testApiDiscoveryCollectionPathPrefersIndexResourceHref', () => {
    // 1.Arrange
    const href = 'http://localhost/webapp/api/cars';
    useApiDiscoveryStore.setState({
      ready: true,
      index: {
        links: { self: 'http://localhost/webapp/api/' },
        resources: {
          cars: { href, queryParams: ['page'] },
        },
      },
    });

    // 2.Act
    const path = useApiDiscoveryStore.getState().collectionPath('cars');

    // 3.Assert
    expect(path).toBe(hrefToRelativeApiPath(href));
  });

  it('testLinksSchemaDocumentsTypedUserDocumentRels', () => {
    // 1.Arrange
    const linkProps = schemaProperties(yaml, 'UserLinks');

    // 2.Act / 3.Assert
    expect(linkProps).toContain('self');
    expect(linkProps).toContain('identityDocument');
    expect(linkProps).toContain('licenseDocument');
    expect(linkProps).toContain('blocked-overdue-reservation');
  });

  it('testClientConfigChatLimitsAreDocumentedInOpenApi', () => {
    // 1.Arrange
    const chatBlock = yaml.match(
      /        chat:\r?\n          type: object\r?\n          description:[\s\S]*?          properties:\r?\n([\s\S]*?)          required: \[maxAttachmentMegabytes, messageMaxLength, historyPageSize, graceDaysAfterFinished\]/,
    );

    // 2.Act
    const documented = chatBlock?.[1] ?? '';

    // 3.Assert
    expect(chatBlock, 'ClientConfig.chat block missing in openapi.yaml').not.toBeNull();
    expect(documented).toContain('maxAttachmentMegabytes');
    expect(documented).toContain('messageMaxLength');
    expect(documented).toContain('historyPageSize');
    expect(documented).toContain('graceDaysAfterFinished');
  });
});
