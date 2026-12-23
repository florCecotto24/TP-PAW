// Types of the API contract that the shared code uses, taken from openapi.yaml. Each feature adds its own.

/** Links of a representation: always `self`. */
export interface Links {
  self: string;
  [rel: string]: string;
}

/** Public view of a user. The private fields are only in the user.private type. */
export interface UserDto {
  forename: string;
  surname: string;
  email?: string;
  phoneNumber?: string | null;
  birthDate?: string | null;
  about?: string | null;
  cbu?: string | null;
  memberSince?: string;
  latestLocale?: string | null;
  /** Only in user.private. */
  emailVerified?: boolean;
  /** The account was deleted: names are placeholders (show a translated label), no photo. */
  deleted: boolean;
  licenseValidated: boolean;
  identityValidated: boolean;
  licenseUploaded?: boolean;
  identityUploaded?: boolean;
  hasProfilePicture?: boolean;
  blocked?: boolean;
  /** Why the account is blocked: `refund_overdue` ends when the receipts are uploaded; `admin` does not. */
  blockReason?: 'admin' | 'refund_overdue' | null;
  /** Reservations with an overdue refund proof (user.private); the most overdue is links.blocked-overdue-reservation. */
  overdueRefundProofCount?: number;
  role?: 'user' | 'admin';
  ratingAsRider?: number | null;
  ratingAsOwner?: number | null;
  links: Links & {
    identityDocument?: string;
    licenseDocument?: string;
    /** Active cars of the user, the same for everyone. */
    cars?: string;
    /** Every car of the user, whatever its status (user.private). */
    'owned-cars'?: string;
    reservations?: string;
    'owned-reservations'?: string;
    favorites?: string;
    /** `GET /cars?favoriteOf=<user URN>`: the user's favorite cars with content (user.private). */
    'favorite-cars'?: string;
    reviews?: string;
    profilePicture?: string;
    /** The reservation whose refund proof is the most overdue, when blocked for refund_overdue. */
    'blocked-overdue-reservation'?: string;
  };
}

/** Body of POST /users. */
export interface UserCreateDto {
  email: string;
  forename: string;
  surname: string;
  password: string;
  passwordConfirm: string;
}

/** ErrorDto uniforme de los ExceptionMappers. */
export interface ErrorDto {
  status: number;
  code?: string;
  message?: string;
  errors?: Array<{ field: string; message: string }>;
}

/** Pagination links of the `Link` header (RFC 5988) and the total of X-Total-Count. */
export interface PageLinks {
  first?: string;
  prev?: string;
  next?: string;
  last?: string;
  total?: number;
}
