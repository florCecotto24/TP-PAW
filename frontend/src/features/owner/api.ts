// Adaptador de la API para el área OWNER. Centraliza llamadas y MIME types para
// que las páginas queden delgadas. Sigue el contrato (vendor MIME, hipervínculos,
// paginación por header). Reusa el cliente del core (sessionClient).

import { sessionClient } from '../../session/sessionStore';
import { getCollectionPath } from '../../api/apiDiscovery';
import { openAuthenticatedBinary } from '../../api/openAuthenticatedBinary';
import { MediaTypes } from '../../api/mediaTypes';
import type { ApiResponse } from '../../api/client';
import { followAllPages } from '../../api/client';
import { encodeMultipart } from '../../api/multipart';
import type { UserDto } from '../../api/types';
import { idFromUri } from '../../api/uri';
import { shiftMonth } from '../../i18n/dateFormat';
import type {
  AvailabilityCreateDto,
  AvailabilityDto,
  BrandDto,
  CarCreateDto,
  CarDto,
  CarEarningsDto,
  CarSummaryDto,
  CarPatchDto,
  CarStatus,
  ModelDto,
  NeighborhoodDto,
  PictureDto,
} from './types';

// Las URN de los DTOs son del tipo "/cars/42". Las rutas del SPA usan :id, así
// que necesitamos pasar de URN -> id y de id -> URN (sin armar URLs "a mano":
// reconstruimos la MISMA URN canónica que la API ya nos dio en `links.self`).
// idFromUri vive en api/uri (helper compartido); se re-exporta para no tocar
// los call sites que lo importan desde aquí.
export { idFromUri };

// ---- Publisher / prerequisitos (identidad + CBU) ----
// El viejo flujo exigía, ANTES de publicar, tener (a) identidad cargada y (b) CBU.
// Replicamos esos dos prerequisitos contra el recurso user.

/** GET /users/{id} → UserDto (para releer identidad/cbu tras cargarlos). Es el usuario propio
 *  (publisher), así que pide la vista PRIVADA: necesita el cbu, que no viaja en la vista pública. */
export function fetchUser(userUri: string): Promise<ApiResponse<UserDto>> {
  return sessionClient.get<UserDto>(userUri, { accept: MediaTypes.userPrivate });
}

/** PATCH /users/{id} con { cbu } (carga del CBU del publisher; respuesta en vista privada). */
export function patchCbu(userUri: string, cbu: string): Promise<ApiResponse<UserDto>> {
  return sessionClient.patch<UserDto>(userUri, { cbu }, {
    accept: MediaTypes.userPrivate,
    contentType: MediaTypes.user,
  });
}

/**
 * Sigue `user.links.identityDocument` para subir el documento de identidad.
 * Mismo mecanismo que usa el área PROFILE y reservas. Tras subirlo, la identidad
 * queda "en revisión" (identityValidated lo fija el admin), pero el documento ya
 * está en el sistema y el prerequisito de publicación se considera cumplido.
 */
export function uploadIdentityDocument(
  user: UserDto,
  file: File,
): Promise<ApiResponse<unknown>> {
  const identityDocument = user.links.identityDocument;
  if (!identityDocument) throw new Error('owner.user.missingIdentityDocumentLink');
  return sessionClient.request(identityDocument, {
    method: 'PUT',
    body: file,
    contentType: file.type || 'application/octet-stream',
  });
}

// ---- Catálogo ----
/**
 * Todas las marcas del catálogo. {@code GET /brands} pagina (máx. 100); hay ~190+
 * en la DB local, así que se siguen los {@code Link: next} hasta completar.
 */
export async function fetchBrands(): Promise<ApiResponse<BrandDto[]>> {
  const first = await sessionClient.get<BrandDto[]>(getCollectionPath('brands'), {
    accept: MediaTypes.brand,
    query: { page: 1, pageSize: 100 },
  });
  if (!first.page.next) {
    return { ...first, data: first.data ?? [] };
  }
  const rest = await followAllPages<BrandDto>(sessionClient, first.page.next, {
    accept: MediaTypes.brand,
  });
  return {
    ...rest,
    data: [...(first.data ?? []), ...(rest.data ?? [])],
  };
}

/** Modelos de una marca: se navega su link `models` (hipervínculo, no URL armada). */
export function fetchModels(brand: BrandDto): Promise<ApiResponse<ModelDto[]>> {
  return sessionClient.follow<ModelDto[]>(brand.links.models, {
    accept: MediaTypes.model,
  });
}

export function createBrand(name: string): Promise<ApiResponse<BrandDto>> {
  return sessionClient.post<BrandDto>(getCollectionPath('brands'), { name }, {
    accept: MediaTypes.brand,
    contentType: MediaTypes.brand,
  });
}

export function createModel(
  brand: BrandDto,
  name: string,
  type: string,
): Promise<ApiResponse<ModelDto>> {
  return sessionClient.post<ModelDto>(getCollectionPath('models'), { brand: brand.links.self, name, type }, {
    accept: MediaTypes.model,
    contentType: MediaTypes.model,
  });
}

// ---- Cars ----
export interface OwnerCarsQuery {
  page?: number;
  pageSize?: number;
  q?: string;
  status?: CarStatus[];
  category?: string[];
  transmission?: string[];
  powertrain?: string[];
  priceMin?: number;
  priceMax?: number;
  rating?: string[];
  sort?: string;
}

export function fetchOwnerCars(
  carsLink: string,
  opts: OwnerCarsQuery = {},
): Promise<ApiResponse<CarSummaryDto[]>> {
  return sessionClient.get<CarSummaryDto[]>(carsLink, {
    accept: MediaTypes.carSummary,
    query: {
      page: opts.page ?? 1,
      pageSize: opts.pageSize ?? 12,
      q: opts.q || undefined,
      status: opts.status?.length ? opts.status : undefined,
      category: opts.category?.length ? opts.category : undefined,
      transmission: opts.transmission?.length ? opts.transmission : undefined,
      powertrain: opts.powertrain?.length ? opts.powertrain : undefined,
      priceMin: opts.priceMin != null ? String(opts.priceMin) : undefined,
      priceMax: opts.priceMax != null ? String(opts.priceMax) : undefined,
      rating: opts.rating?.length ? opts.rating : undefined,
      sort: opts.sort || undefined,
    },
  });
}

export function fetchCar(carSelf: string): Promise<ApiResponse<CarDto>> {
  return sessionClient.follow<CarDto>(carSelf, { accept: MediaTypes.carPrivate });
}

/**
 * POST /cars como multipart/form-data: parte `car` (JSON, sin filename),
 * `pictures` e `insurance` opcional. El body se arma a mano con boundary
 * explícito: si el browser manda `multipart/form-data` sin boundary, Jersey
 * responde 400 genérico ({@code BadRequestException} / ~68 bytes).
 */
export async function publishCar(
  car: CarCreateDto,
  pictures: File[],
  insurance: File | null,
): Promise<ApiResponse<CarDto>> {
  const parts = [
    {
      name: 'car',
      value: JSON.stringify(car),
      contentType: MediaTypes.car,
    },
    ...pictures.map((pic) => ({
      name: 'pictures',
      value: pic,
      filename: pic.name || 'picture',
      contentType: pic.type || 'application/octet-stream',
    })),
  ];
  if (insurance) {
    parts.push({
      name: 'insurance',
      value: insurance,
      filename: insurance.name || 'insurance',
      contentType: insurance.type || 'application/octet-stream',
    });
  }

  const { body, contentType } = await encodeMultipart(parts);
  return sessionClient.post<CarDto>(getCollectionPath('cars'), body, {
    accept: MediaTypes.carPrivate,
    contentType,
  });
}

/** The car's `price-insight` link already names the car to leave out of the comparison. */
export function fetchPriceMarketInsight(
  priceInsightLink: string,
): Promise<ApiResponse<{ minPrice: number; maxPrice: number; averagePrice: number; sampleCount: number } | undefined>> {
  return sessionClient.follow(priceInsightLink, { accept: MediaTypes.priceMarketInsight });
}

export function patchCar(carSelf: string, patch: CarPatchDto): Promise<ApiResponse<CarDto>> {
  return sessionClient.patch<CarDto>(carSelf, patch, {
    accept: MediaTypes.carPrivate,
    contentType: MediaTypes.car,
  });
}

export function deactivateCar(carSelf: string): Promise<ApiResponse<unknown>> {
  return sessionClient.del(carSelf, { accept: MediaTypes.car });
}

export function fetchCarEarnings(earningsLink: string): Promise<ApiResponse<CarEarningsDto>> {
  return sessionClient.follow<CarEarningsDto>(earningsLink, { accept: MediaTypes.carEarnings });
}

// ---- Availabilities (sub-recurso) ----
export function fetchAvailabilities(
  car: CarDto,
  month?: string,
): Promise<ApiResponse<AvailabilityDto[]>> {
  return sessionClient.follow<AvailabilityDto[]>(car.links.availabilities, {
    accept: MediaTypes.availability,
    query: { month: month || undefined, pageSize: 100 },
  });
}

export function createAvailability(
  car: CarDto,
  body: AvailabilityCreateDto,
): Promise<ApiResponse<AvailabilityDto>> {
  return sessionClient.request<AvailabilityDto>(car.links.availabilities, {
    method: 'POST',
    accept: MediaTypes.availabilityPrivate,
    contentType: MediaTypes.availability,
    body,
  });
}

/** Stable UI key: a stored period by its `self`; a month stretch (no `self`) by its kind and dates. */
export function availabilityIdentity(
  a: Pick<AvailabilityDto, 'startDate' | 'endDate' | 'kind' | 'links'>,
): string {
  if (a.links.self) return a.links.self;
  return `${a.kind}:${a.startDate}:${a.endDate}`;
}

/**
 * The stored period a month stretch comes from (`links.availability`): the resource that is edited. The
 * stretch only has the stretch's dates and the public location; the owner's copy of the period
 * (`availability.private`) adds the street number.
 */
export function fetchAvailability(link: string): Promise<ApiResponse<AvailabilityDto>> {
  return sessionClient.follow<AvailabilityDto>(link, { accept: MediaTypes.availabilityPrivate });
}

/** Edits a stored period with one PATCH on its `self`: the server applies it in a single transaction. */
export function updateAvailability(
  period: AvailabilityDto,
  body: AvailabilityCreateDto,
): Promise<ApiResponse<AvailabilityDto>> {
  const self = period.links.self;
  if (!self) {
    throw new Error('owner.availability.missingSelfLink');
  }
  return sessionClient.patch<AvailabilityDto>(self, body, {
    accept: MediaTypes.availabilityPrivate,
    contentType: MediaTypes.availability,
  });
}

/** Withdraws exactly the days of a month stretch: DELETE on the car's collection with its range. */
export function withdrawStretch(
  car: CarDto,
  stretch: AvailabilityDto,
): Promise<ApiResponse<unknown>> {
  const collection = car.links.availabilities;
  if (!collection) {
    throw new Error('owner.availability.missingCollectionLink');
  }
  return sessionClient.del(collection, {
    accept: MediaTypes.availability,
    query: { from: stretch.startDate, until: stretch.endDate },
  });
}

/** Offered stretches of every month the range touches, to warn before a new period covers them. */
export async function fetchOfferedStretchesInRange(
  car: CarDto,
  startYmd: string,
  endYmd: string,
): Promise<AvailabilityDto[]> {
  const months: string[] = [];
  const lastMonth = endYmd.slice(0, 7);
  for (let m = startYmd.slice(0, 7); m <= lastMonth && months.length < 24; m = shiftMonth(m, 1)) {
    months.push(m);
  }
  const pages = await Promise.all(months.map((m) => fetchAvailabilities(car, m)));
  return pages
    .flatMap((res) => res.data ?? [])
    .filter((s) => s.kind === 'offered' && s.startDate <= endYmd && startYmd <= s.endDate);
}

// ---- Gallery (sub-recurso débil) ----
export async function fetchPictures(car: CarDto): Promise<ApiResponse<PictureDto[]>> {
  const pictures = car.links.pictures;
  if (!pictures) throw new Error('owner.pictures.missingLink');
  const res = await followAllPages<PictureDto>(sessionClient, pictures, {
    accept: MediaTypes.picture,
  });
  return {
    ...res,
    data: (res.data ?? []).sort((a, b) => a.displayOrder - b.displayOrder),
  };
}

export async function addPicture(
  car: CarDto,
  file: File,
): Promise<ApiResponse<unknown>> {
  const pictures = car.links.pictures;
  if (!pictures) throw new Error('owner.pictures.missingLink');
  const parts = [
    {
      name: 'file',
      value: file,
      filename: file.name || 'picture',
      contentType: file.type || 'application/octet-stream',
    },
  ];
  const { body, contentType } = await encodeMultipart(parts);
  return sessionClient.request(pictures, {
    method: 'POST',
    accept: MediaTypes.picture,
    body,
    contentType,
  });
}

export function deletePicture(picture: PictureDto): Promise<ApiResponse<unknown>> {
  const self = picture.links.self;
  if (!self) throw new Error('owner.pictures.missingSelfLink');
  return sessionClient.del(self, { accept: MediaTypes.picture });
}

// ---- Insurance (binario, octet-stream, PUT) ----
export function uploadInsurance(car: CarDto, file: File): Promise<ApiResponse<unknown>> {
  const insurance = car.links.insurance;
  if (!insurance) throw new Error('owner.insurance.missingLink');
  return sessionClient.put(insurance, file, {
    contentType: file.type || 'application/octet-stream',
    extraHeaders: file.name ? { 'X-Ryden-Filename': file.name } : undefined,
  });
}

export async function openInsurance(car: CarDto): Promise<boolean> {
  const insurance = car.links.insurance;
  if (!insurance) throw new Error('owner.insurance.missingLink');
  return openAuthenticatedBinary(insurance);
}

export function deleteInsurance(car: CarDto): Promise<ApiResponse<unknown>> {
  const insurance = car.links.insurance;
  if (!insurance) throw new Error('owner.insurance.missingLink');
  return sessionClient.del(insurance);
}

// ---- Neighborhoods (catálogo para el select de disponibilidad) ----
export function fetchNeighborhoods(): Promise<ApiResponse<NeighborhoodDto[]>> {
  return sessionClient.get<NeighborhoodDto[]>(getCollectionPath('neighborhoods'), {
    accept: MediaTypes.neighborhood,
  });
}
