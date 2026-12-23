// API access for the reservations area: a thin wrapper over sessionClient, one call per operation and no UI
// logic.
import { getCollectionPath } from '../../api/apiDiscovery';
import { sameResource } from '../../api/uri';
import { type ApiResponse } from '../../api/client';
import { encodeMultipart } from '../../api/multipart';
import { sessionClient } from '../../session/sessionStore';
import { chatLimits } from './chatAttachment';
import { MediaTypes } from '../../api/mediaTypes';
import { idFromUri } from '../../api/uri';
import { openAuthenticatedBinary } from '../../api/openAuthenticatedBinary';
import { getPrivateUser, putUserDocument } from '../../api/users';
import type {
  MessageDto,
  PickupPeriodDto,
  ReservationCreateDto,
  ReservationDto,
  ReservationSummaryDto,
  ReservationPatchDto,
  ReviewDto,
} from './types';
import type { MultipartPart } from '../../api/multipart';

// idFromUri ("/reservations/42" -> "42") lives in api/uri; it is re-exported for the callers that import it
// from here.
export { idFromUri };

export interface ReservationListQuery {
  /** URN of the car (`links.self`); the rider or owner is already in the user's reservations link. */
  car?: string;
  status?: string | string[];
  q?: string;
  category?: string | string[];
  transmission?: string | string[];
  powertrain?: string | string[];
  priceMin?: number;
  priceMax?: number;
  rating?: string | string[];
  sort?: 'recent' | 'oldest' | 'price_asc' | 'price_desc';
  page?: number;
  pageSize?: number;
}

function toQueryArray(value?: string | string[]): string[] | undefined {
  if (value == null) return undefined;
  const items = Array.isArray(value) ? value : [value];
  const out = items.map((v) => String(v).trim()).filter(Boolean);
  return out.length > 0 ? out : undefined;
}

export async function listReservations(
  q: ReservationListQuery,
  reservationsLink: string,
): Promise<ApiResponse<ReservationSummaryDto[]>> {
  // Always start from the reservations link of a user or of a car: never build the
  // global `/reservations` collection path with a rider or owner filter.
  if (!reservationsLink.trim()) {
    throw new Error('reservations.list.missingLink');
  }
  const res = await sessionClient.follow<ReservationSummaryDto[]>(reservationsLink, {
    accept: MediaTypes.reservationSummaryList,
    query: {
      // The rider or owner (and the car, in a car's link) is already in the link; only the other filters remain.
      car: q.car,
      status: toQueryArray(q.status),
      q: q.q,
      category: toQueryArray(q.category),
      transmission: toQueryArray(q.transmission),
      powertrain: toQueryArray(q.powertrain),
      priceMin: q.priceMin,
      priceMax: q.priceMax,
      rating: toQueryArray(q.rating),
      sort: q.sort,
      page: q.page,
      pageSize: q.pageSize,
    },
  });
  return { ...res, data: res.data ?? [] };
}

export function getReservation(uri: string): Promise<ApiResponse<ReservationDto>> {
  return sessionClient.follow<ReservationDto>(uri, { accept: MediaTypes.reservation });
}

/** The period of `links.availability`; the view with the street number is a 403 until the rider has paid. */
export function getPickupPeriod(uri: string, withNumber: boolean): Promise<ApiResponse<PickupPeriodDto>> {
  return sessionClient.follow<PickupPeriodDto>(uri, {
    accept: withNumber ? MediaTypes.availabilityPrivate : MediaTypes.availability,
  });
}

export function getNeighborhood(uri: string): Promise<ApiResponse<{ name: string }>> {
  return sessionClient.follow<{ name: string }>(uri, { accept: MediaTypes.neighborhood });
}

// ---- Data for the reservation form ----

/** The least of the rider needed to check their documents (license, identity) and account details. */
export interface RiderUserView {
  forename: string;
  surname: string;
  email: string;
  licenseValidated: boolean;
  identityValidated: boolean;
  licenseUploaded?: boolean;
  identityUploaded?: boolean;
  links: Record<string, string> & {
    identityDocument?: string;
    licenseDocument?: string;
  };
}

export interface CarSummaryView {
  brandName: string | null;
  modelName: string | null;
  minimumRentalDays?: number;
  links: Record<string, string>;
}

/** The signed-in rider for the summary of the new reservation, in the private view (it shows their email). */
export function getUser(userUri: string): Promise<ApiResponse<RiderUserView>> {
  return getPrivateUser<RiderUserView>(userUri);
}

export function getCarSummary(carUri: string): Promise<ApiResponse<CarSummaryView>> {
  return sessionClient.follow<CarSummaryView>(carUri, { accept: MediaTypes.carSummary });
}

/** The car of the reservation: brand and model, transmission, powertrain, minimum days and owner. */
export interface CarDetailView {
  brandName: string | null;
  modelName: string | null;
  transmission?: string;
  powertrain?: string;
  minimumRentalDays?: number;
  links: Record<string, string>;
}

export function getCar(carUri: string): Promise<ApiResponse<CarDetailView>> {
  return sessionClient.follow<CarDetailView>(carUri, { accept: MediaTypes.car });
}

/** Contact details of the other participant, for the contact panel (`UserContactDto`). */
export interface UserContactView {
  forename: string;
  surname: string;
  /** Null when the account was deleted. */
  email?: string | null;
  phoneNumber?: string | null;
  /** CBU for the payment or the refund; null when not set or the account was deleted. */
  cbu?: string | null;
  /** An admin validated the document; both false when the account was deleted. */
  licenseValidated: boolean;
  identityValidated: boolean;
  /** The account was deleted: no contact details, placeholder names. */
  deleted: boolean;
  hasProfilePicture?: boolean;
  links: Record<string, string>;
}

export function getUserContact(userUri: string): Promise<ApiResponse<UserContactView>> {
  return sessionClient.follow<UserContactView>(userUri, { accept: MediaTypes.userContact });
}

/** Uploads a document of the rider (license or identity) with a PUT of the file, in its own type. */
export function uploadUserDocument(
  user: Pick<RiderUserView, 'links'>,
  type: 'license' | 'identity',
  file: File,
): Promise<ApiResponse<unknown>> {
  const documentLink = type === 'identity'
    ? user.links.identityDocument
    : user.links.licenseDocument;
  if (!documentLink) throw new Error('reservation.user.missingDocumentLink');
  return putUserDocument(documentLink, file);
}

/** Opens an authenticated binary resource (a receipt, an attachment) in a new tab. */
export async function openBinaryLink(link: string): Promise<boolean> {
  return openAuthenticatedBinary(link);
}

export function createReservation(
  body: ReservationCreateDto,
): Promise<ApiResponse<ReservationDto>> {
  return sessionClient.post<ReservationDto>(getCollectionPath('reservations'), body, {
    accept: MediaTypes.reservation,
    contentType: MediaTypes.reservationCreate,
  });
}

export function patchReservation(
  uri: string,
  body: ReservationPatchDto,
): Promise<ApiResponse<ReservationDto>> {
  return sessionClient.patch<ReservationDto>(uri, body, {
    accept: MediaTypes.reservation,
    contentType: MediaTypes.reservation,
  });
}

/**
 * Uploads a payment or refund receipt. The server checks the file's real Content-Type (image/* or
 * application/pdf), so it is never sent as octet-stream.
 */
export function uploadReceipt(receiptUri: string, file: File): Promise<ApiResponse<unknown>> {
  return sessionClient.put<unknown>(receiptUri, file, {
    contentType: receiptContentType(file),
  });
}

/** Stores the payment receipt and then confirms the payment, which accepts the pending reservation. */
export async function submitPaymentReceipt(
  links: { self: string; 'payment-receipt'?: string },
  file: File,
): Promise<ApiResponse<ReservationDto>> {
  const receiptUri = links['payment-receipt'];
  if (!receiptUri) throw new Error('missing payment-receipt link');
  await uploadReceipt(receiptUri, file);
  return patchReservation(links.self, { status: 'accepted' });
}

function receiptContentType(file: File): string {
  const declared = (file.type || '').trim().toLowerCase();
  if (declared.startsWith('image/') || declared === 'application/pdf') {
    return declared;
  }
  const name = (file.name || '').toLowerCase();
  if (name.endsWith('.pdf')) return 'application/pdf';
  if (/\.(jpe?g)$/.test(name)) return 'image/jpeg';
  if (name.endsWith('.png')) return 'image/png';
  if (name.endsWith('.gif')) return 'image/gif';
  if (name.endsWith('.webp')) return 'image/webp';
  return declared || 'application/octet-stream';
}

export interface ReviewInput {
  rating: number;
  comment: string;
  image?: File | null;
}

/** Posts a review (multipart) to the `reviews` collection of the API index, with the reservation URN in the body. */
export async function postReview(
  reservationUri: string,
  input: ReviewInput,
): Promise<ApiResponse<ReviewDto>> {
  const parts: MultipartPart[] = [
    { name: 'reservationUri', value: reservationUri },
    { name: 'rating', value: String(input.rating) },
    { name: 'comment', value: input.comment ?? '' },
  ];
  if (input.image) {
    parts.push({
      name: 'image',
      value: input.image,
      filename: input.image.name || 'review-image',
      contentType: input.image.type || 'application/octet-stream',
    });
  }
  const { body, contentType } = await encodeMultipart(parts);
  return sessionClient.post<ReviewDto>(getCollectionPath('reviews'), body, {
    accept: MediaTypes.review,
    contentType,
  });
}

export async function listReviews(reviewsUri: string): Promise<ApiResponse<ReviewDto[]>> {
  const res = await sessionClient.follow<ReviewDto[]>(reviewsUri, { accept: MediaTypes.reviewList });
  return { ...res, data: res.data ?? [] };
}

export function listMessages(
  messagesUri: string,
  opts: { after?: string; page?: number; pageSize?: number } = {},
): Promise<ApiResponse<MessageDto[]>> {
  // `after` is the URN (`links.self`) of the newest message the client already has.
  return sessionClient.get<MessageDto[]>(messagesUri, {
    accept: MediaTypes.messageList,
    query: { after: opts.after, page: opts.page, pageSize: opts.pageSize },
  });
}

/**
 * The last page of the history only holds what is left over (one message out of 13), so a short one comes with
 * the page before it (`Link` rel=prev), whose own `prev` is then the way to older messages. A caller that already
 * has that page passes it as `before`, and it is not asked for again.
 */
export async function completeNewestPage(
  res: ApiResponse<MessageDto[]>,
  before?: ApiResponse<MessageDto[]>,
): Promise<ApiResponse<MessageDto[]>> {
  const newest = res.data ?? [];
  if (res.page.next || !res.page.prev || newest.length >= chatLimits().historyPageSize) {
    return { ...res, data: newest };
  }
  const previous = before ?? (await followMessagesPage(res.page.prev));
  return { ...res, data: [...(previous.data ?? []), ...newest], page: { ...res.page, prev: previous.page.prev } };
}

/** Loads the newest messages of the history (`Link` rel=last, or computed from X-Total-Count). */
export async function listMessagesLatestPage(
  messagesUri: string,
): Promise<ApiResponse<MessageDto[]>> {
  const probe = await sessionClient.get<MessageDto[]>(messagesUri, {
    accept: MediaTypes.messageList,
    query: { page: 1, pageSize: chatLimits().historyPageSize },
  });
  // Without a next link the first page is already the newest one (or the chat is empty).
  if (!probe.page.next) {
    return { ...probe, data: probe.data ?? [] };
  }
  if (probe.page.last) {
    const onlyTwoPages = probe.page.next === probe.page.last;
    return completeNewestPage(await followMessagesPage(probe.page.last), onlyTwoPages ? probe : undefined);
  }
  const total = probe.page.total ?? 0;
  const pageSize = chatLimits().historyPageSize;
  const lastPage = Math.max(1, Math.ceil(total / pageSize));
  return completeNewestPage(
    await listMessages(messagesUri, { page: lastPage, pageSize }),
    lastPage === 2 ? probe : undefined,
  );
}

/** Follows a page link of the chat history (`Link` rel first/prev/next/last). */
export function followMessagesPage(link: string): Promise<ApiResponse<MessageDto[]>> {
  return sessionClient.follow<MessageDto[]>(link, { accept: MediaTypes.messageList });
}

/** At most this many batches per poll: a chat that keeps growing waits for the next poll. */
const MAX_POLL_BATCHES = 5;

/**
 * The messages after `after` (the newest the client has), following the `next` link the API sends
 * while a batch comes full. Empty when there is nothing new.
 */
export async function pollMessagesAfter(messagesUri: string, after: string | undefined): Promise<MessageDto[]> {
  const collected: MessageDto[] = [];
  let res = await listMessages(messagesUri, { after });
  for (let batch = 1; ; batch++) {
    collected.push(...(res.data ?? []));
    if (!res.page.next || batch >= MAX_POLL_BATCHES) return collected;
    res = await followMessagesPage(res.page.next);
  }
}

/**
 * Marks a received message as seen (`PATCH` with `{"seen": true}` on its own URN); the server marks the
 * earlier received messages too ("read up to here"). Kept apart from the GET so reading never mutates.
 */
export async function markMessageSeen(messageSelf: string): Promise<void> {
  await sessionClient.patch(messageSelf, { seen: true }, {
    accept: MediaTypes.message,
    contentType: MediaTypes.message,
  });
}

/** The newest message in `messages` that the viewer received and has not seen yet, if any. */
export function lastUnseenReceived(messages: MessageDto[], myUri: string | null | undefined): MessageDto | null {
  for (let i = messages.length - 1; i >= 0; i -= 1) {
    const msg = messages[i];
    if (!sameResource(msg.links.sender, myUri) && !msg.seen) {
      return msg;
    }
  }
  return null;
}

