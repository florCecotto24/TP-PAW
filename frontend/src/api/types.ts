// Tipos del contrato de la API (subconjunto usado por la infra core).
// Derivados de openapi.yaml. Las páginas de feature (F9) extienden esto.

/** Bloque de hipervínculos presente en TODA representación (siempre `self`). */
export interface Links {
  self: string;
  [rel: string]: string;
}

/** DTO de usuario público (lectura). Campos privados solo en user.private MIME. */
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
  emailVerified: boolean;
  /** The account was deleted: names are placeholders (show a translated label), no photo. */
  deleted: boolean;
  licenseValidated: boolean;
  identityValidated: boolean;
  licenseUploaded?: boolean;
  identityUploaded?: boolean;
  hasProfilePicture?: boolean;
  blocked?: boolean;
  /** Por qué está bloqueado: `refund_overdue` se levanta solo al subir los comprobantes; `admin`, no. */
  blockReason?: 'admin' | 'refund_overdue' | null;
  /** Deep-link a la reserva con comprobante de reembolso vencido (links.blocked-overdue-reservation). */
  role?: 'user' | 'admin';
  ratingAsRider?: number | null;
  ratingAsOwner?: number | null;
  links: Links & {
    identityDocument?: string;
    licenseDocument?: string;
    cars?: string;
    reservations?: string;
    'owned-reservations'?: string;
    favorites?: string;
    /** `GET /cars?favoriteOf=<user URN>`: the user's favorite cars with content (user.private). */
    'favorite-cars'?: string;
    reviews?: string;
    profilePicture?: string;
    /** Present while email is unverified — POST re-issues the verification OTP. */
    credentials?: string;
  };
}

/** Cuerpo para registrar un usuario (POST /users). */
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

/** Links de paginación parseados del header `Link` (RFC 5988) + X-Total-Count. */
export interface PageLinks {
  first?: string;
  prev?: string;
  next?: string;
  last?: string;
  total?: number;
}
