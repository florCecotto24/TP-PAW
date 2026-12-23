// Vendor MIME types of the API, for `Accept` and `Content-Type`: `application/vnd.paw.<entity>.vN+json`, never a bare
// `application/json`. Binaries keep their own type (image/*, application/pdf, application/octet-stream).

export const MediaTypes = {
  api: 'application/vnd.paw.api.v1+json',
  config: 'application/vnd.paw.config.v1+json',
  user: 'application/vnd.paw.user.v1+json',
  // Private view of a user (email, CBU, phone, role, block, documents). The API gives it to that user and to an admin,
  // and answers 403 to anyone else.
  userPrivate: 'application/vnd.paw.user.private.v1+json',
  // Name, email and phone of a user, for whoever shares a reservation with them. Same URN as `user`.
  userContact: 'application/vnd.paw.user.contact.v1+json',
  // POST /users body that creates an account; the answer is a `user`.
  userCreate: 'application/vnd.paw.user.create.v1+json',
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
  // An array has its own type: the one of its items plus `.list`.
  userPrivateList: 'application/vnd.paw.user.private.list.v1+json',
  favoriteList: 'application/vnd.paw.favorite.list.v1+json',
  reviewList: 'application/vnd.paw.review.list.v1+json',
  carSummaryList: 'application/vnd.paw.car.summary.list.v1+json',
  carPrivateList: 'application/vnd.paw.car.private.list.v1+json',
  availabilityList: 'application/vnd.paw.availability.list.v1+json',
  bookableSegmentList: 'application/vnd.paw.bookablesegment.list.v1+json',
  pictureList: 'application/vnd.paw.picture.list.v1+json',
  reservationSummaryList: 'application/vnd.paw.reservation.summary.list.v1+json',
  messageList: 'application/vnd.paw.message.list.v1+json',
  brandList: 'application/vnd.paw.brand.list.v1+json',
  modelList: 'application/vnd.paw.model.list.v1+json',
  neighborhoodList: 'application/vnd.paw.neighborhood.list.v1+json',
  error: 'application/vnd.paw.error.v1+json',
  validationError: 'application/vnd.paw.validation-error.v1+json',
} as const;

export type MediaType = (typeof MediaTypes)[keyof typeof MediaTypes];
