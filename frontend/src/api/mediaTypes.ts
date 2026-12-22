// MIME types propios de la API (LINEAMIENTOS §1.7).
// NUNCA usar `application/json` genérico: cada recurso negocia su vendor type
// versionado `application/vnd.paw.<entidad>.vN+json`.
//
// Se usan en `Accept` (lecturas) y `Content-Type` (escrituras). Los binarios
// (imágenes, documentos, comprobantes) NO se versionan: se piden/suben como
// image/* u application/octet-stream (decisión D8), por eso no están acá.

export const MediaTypes = {
  api: 'application/vnd.paw.api.v1+json',
  config: 'application/vnd.paw.config.v1+json',
  user: 'application/vnd.paw.user.v1+json',
  // Vista privada del usuario (email, cbu, teléfono, rol, blocked, KYC). El server la devuelve solo a
  // self/admin y tira 403 si se pide sin permiso. Se usa para "mi perfil", el publisher y el admin.
  userPrivate: 'application/vnd.paw.user.private.v1+json',
  // Name, email and phone of a user, for whoever shares a reservation with them. Same URN as `user`.
  userContact: 'application/vnd.paw.user.contact.v1+json',
  // POST /users bodies {"email": …} that ask for a password-reset code or a new verification code.
  userPasswordReset: 'application/vnd.paw.user.password-reset.v1+json',
  userVerificationCode: 'application/vnd.paw.user.verification-code.v1+json',
  favorite: 'application/vnd.paw.favorite.v1+json',
  carSummary: 'application/vnd.paw.car.summary.v1+json',
  car: 'application/vnd.paw.car.v1+json',
  // Owner/admin detail (includes plate). Same URN as `car`; 403 if Accept private without ACL.
  carPrivate: 'application/vnd.paw.car.private.v1+json',
  // Owner/admin earnings and reservation metrics for a single car.
  carEarnings: 'application/vnd.paw.car.earnings.v1+json',
  availability: 'application/vnd.paw.availability.v1+json',
  // A stored period with its street number, for the owner and the rider who paid. Same URN; 403 for anyone else.
  availabilityPrivate: 'application/vnd.paw.availability.private.v1+json',
  picture: 'application/vnd.paw.picture.v1+json',
  reservationSummary: 'application/vnd.paw.reservation.summary.v1+json',
  reservation: 'application/vnd.paw.reservation.v1+json',
  // The body of POST /reservations: car and availability by URN plus the dates.
  reservationCreate: 'application/vnd.paw.reservation.create.v1+json',
  message: 'application/vnd.paw.message.v1+json',
  review: 'application/vnd.paw.review.v1+json',
  brand: 'application/vnd.paw.brand.v1+json',
  model: 'application/vnd.paw.model.v1+json',
  priceMarketInsight: 'application/vnd.paw.pricemarketinsight.v1+json',
  neighborhood: 'application/vnd.paw.neighborhood.v1+json',
  bookableSegment: 'application/vnd.paw.bookablesegment.v1+json',
  error: 'application/vnd.paw.error.v1+json',
  validationError: 'application/vnd.paw.validation-error.v1+json',
} as const;

export type MediaType = (typeof MediaTypes)[keyof typeof MediaTypes];
