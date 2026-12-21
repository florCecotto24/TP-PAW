// Capa de acceso a la API para el área RESERVATIONS.
// Thin wrapper sobre sessionClient: una llamada por operación, sin lógica de UI.
import { getCollectionPath } from '../../api/apiDiscovery';
import { sameResource } from '../../api/uri';
import { type ApiResponse } from '../../api/client';
import { encodeMultipart } from '../../api/multipart';
import { sessionClient } from '../../session/sessionStore';
import { chatLimits } from './chatAttachment';
import { MediaTypes } from '../../api/mediaTypes';
import { idFromUri } from '../../api/uri';
import { openAuthenticatedBinary } from '../../api/openAuthenticatedBinary';
import type {
  MessageDto,
  ReservationCreateDto,
  ReservationDto,
  ReservationSummaryDto,
  ReservationPatchDto,
  ReviewDto,
} from './types';
import type { MultipartPart } from '../../api/multipart';

// Las URN canónicas viven en `links`; el carId de la ruta /reservar/:carId se
// recibe del front para la URL del SPA. Preferir `location.state.carSelf` o
// `links.*` del DTO padre; el fallback `/cars/{id}` queda solo para bookmarks.

// idFromUri ("/reservations/42" -> "42") vive en api/uri (helper compartido);
// se re-exporta para no tocar los call sites que lo importan desde aquí.
export { idFromUri };

export interface ReservationListQuery {
  /** URN of the car (`links.self`); the rider or owner is already in the user's reservations link. */
  car?: string;
  status?: string | string[];
  riderStatus?: string | string[];
  q?: string;
  category?: string | string[];
  transmission?: string | string[];
  powertrain?: string | string[];
  priceMin?: number;
  priceMax?: number;
  rating?: string | string[];
  sort?: 'recent' | 'start_date' | 'price_asc' | 'price_desc';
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
  // Always start from a user (or owned) reservations link: never build the
  // global `/reservations` collection path with a rider or owner filter.
  if (!reservationsLink.trim()) {
    throw new Error('reservations.list.missingLink');
  }
  const res = await sessionClient.follow<ReservationSummaryDto[]>(reservationsLink, {
    accept: MediaTypes.reservationSummary,
    query: {
      // The rider or owner is already in the user's link; only the other filters remain.
      car: q.car,
      status: toQueryArray(q.status),
      riderStatus: toQueryArray(q.riderStatus),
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

// ---- Datos para el formulario de reserva ----

/** Vista mínima del rider para chequear documentos (licencia/identidad) y datos de cuenta. */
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
  brandName: string;
  modelName: string;
  minimumRentalDays?: number;
  links: Record<string, string>;
}

/** Usuario propio (rider) para el resumen de la nueva reserva: vista PRIVADA (muestra su email). */
export function getUser(userUri: string): Promise<ApiResponse<RiderUserView>> {
  return sessionClient.follow<RiderUserView>(userUri, { accept: MediaTypes.userPrivate });
}

export function getCarSummary(carUri: string): Promise<ApiResponse<CarSummaryView>> {
  return sessionClient.follow<CarSummaryView>(carUri, { accept: MediaTypes.carSummary });
}

/** Vista del auto de la reserva (marca/modelo, transmisión, combustible, dueño). */
export interface CarDetailView {
  brandName: string;
  modelName: string;
  transmission?: string;
  powertrain?: string;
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
  /** The account was deleted: no contact details, placeholder names. */
  deleted: boolean;
  links: Record<string, string>;
}

export function getUserContact(userUri: string): Promise<ApiResponse<UserContactView>> {
  return sessionClient.follow<UserContactView>(userUri, { accept: MediaTypes.userContact });
}

/** Sube un documento del rider (licencia/identidad) — PUT octet-stream. */
export function uploadUserDocument(
  user: Pick<RiderUserView, 'links'>,
  type: 'license' | 'identity',
  file: File,
): Promise<ApiResponse<unknown>> {
  const documentLink = type === 'identity'
    ? user.links.identityDocument
    : user.links.licenseDocument;
  if (!documentLink) throw new Error('reservation.user.missingDocumentLink');
  return sessionClient.request(documentLink, {
    method: 'PUT',
    body: file,
    contentType: file.type || 'application/octet-stream',
  });
}

/** Abre un recurso binario autenticado (comprobante, adjunto) en pestaña nueva. */
export async function openBinaryLink(link: string): Promise<boolean> {
  return openAuthenticatedBinary(link);
}

export function createReservation(
  body: ReservationCreateDto,
): Promise<ApiResponse<ReservationDto>> {
  return sessionClient.post<ReservationDto>(getCollectionPath('reservations'), body, {
    accept: MediaTypes.reservation,
    contentType: MediaTypes.reservation,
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

/** Sube un comprobante (pago o reintegro). El Content-Type real del archivo
 *  (image/* o application/pdf) es lo que valida el server; no usar octet-stream. */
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

/** POST review (multipart) a la colección discovery {@code reviews}; URN de reserva en el body. */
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
  const res = await sessionClient.follow<ReviewDto[]>(reviewsUri, { accept: MediaTypes.review });
  return { ...res, data: res.data ?? [] };
}

export function listMessages(
  messagesUri: string,
  opts: { after?: string; page?: number; pageSize?: number } = {},
): Promise<ApiResponse<MessageDto[]>> {
  // `after` is the URN (`links.self`) of the newest message the client already has.
  return sessionClient.get<MessageDto[]>(messagesUri, {
    accept: MediaTypes.message,
    query: { after: opts.after, page: opts.page, pageSize: opts.pageSize },
  });
}

/** Carga la página más reciente del historial (Link rel=last o cálculo por X-Total-Count). */
export async function listMessagesLatestPage(
  messagesUri: string,
): Promise<ApiResponse<MessageDto[]>> {
  const probe = await sessionClient.get<MessageDto[]>(messagesUri, {
    accept: MediaTypes.message,
    query: { page: 1, pageSize: chatLimits().historyPageSize },
  });
  if (probe.status === 204 || (probe.page.total ?? 0) === 0) {
    return { ...probe, data: [] };
  }
  if (probe.page.last) {
    return sessionClient.follow<MessageDto[]>(probe.page.last, { accept: MediaTypes.message });
  }
  const total = probe.page.total ?? 0;
  const pageSize = chatLimits().historyPageSize;
  const lastPage = Math.max(1, Math.ceil(total / pageSize));
  return listMessages(messagesUri, { page: lastPage, pageSize });
}

/** Follows a page link of the chat history (`Link` rel first/prev/next/last). */
export function followMessagesPage(link: string): Promise<ApiResponse<MessageDto[]>> {
  return sessionClient.follow<MessageDto[]>(link, { accept: MediaTypes.message });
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

/** Envía un mensaje (multipart: body + file opcional). */
export async function sendMessage(
  messagesUri: string,
  body: string,
  file?: File | null,
): Promise<ApiResponse<MessageDto>> {
  const parts: MultipartPart[] = [{ name: 'body', value: body ?? '' }];
  if (file) {
    parts.push({
      name: 'file',
      value: file,
      filename: file.name || 'attachment',
      contentType: file.type || 'application/octet-stream',
    });
  }
  const { body: payload, contentType } = await encodeMultipart(parts);
  return sessionClient.post<MessageDto>(messagesUri, payload, {
    accept: MediaTypes.message,
    contentType,
  });
}
