// Types of the profile feature, from openapi.yaml.

/** Links of a representation: `self` always, the others when they apply. */
export interface Links {
  self: string;
  profilePicture?: string;
  cars?: string;
  reservations?: string;
  'owned-reservations'?: string;
  favorites?: string;
  /** `GET /cars?favoriteOf=<user URN>` (solo user.private). */
  'favorite-cars'?: string;
  identityDocument?: string;
  licenseDocument?: string;
  reviews?: string;
  [rel: string]: string | undefined;
}

export type UserRole = 'user' | 'admin';

/**
 * Public view (user.v1): no email, CBU, phone, role or block. The private one (user.private.v1) has them, for that user and
 * admins only.
 */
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
  emailVerified?: boolean;
  /** The account was deleted: names are placeholders (show a translated label), no photo. */
  deleted: boolean;
  /** Present only on {@code user.private.v1}. */
  licenseValidated?: boolean;
  identityValidated?: boolean;
  licenseUploaded?: boolean;
  identityUploaded?: boolean;
  /** Present only on {@code user.private.v1} — bytes exist; links.profilePicture is always announced. */
  hasProfilePicture?: boolean;
  blocked?: boolean;
  role?: UserRole;
  ratingAsRider?: number | null;
  ratingAsOwner?: number | null;
  links: Links;
}

/** Body of PATCH /users/{id}: only the fields that change. */
export interface UserPatchDto {
  forename?: string;
  surname?: string;
  phoneNumber?: string;
  birthDate?: string;
  about?: string;
  cbu?: string;
  latestLocale?: string;
  password?: string;
  passwordConfirm?: string;
  currentPassword?: string;
}

/** Fields of the own profile, without the password. */
export interface ProfileFormValues {
  forename: string;
  surname: string;
  phoneNumber: string;
  birthDate: string;
  about: string;
  cbu: string;
}

/** Documents that the private user links to. */
export type DocumentType = 'license' | 'identity';

export type CarType =
  | 'sedan'
  | 'hatchback'
  | 'suv'
  | 'coupe'
  | 'convertible'
  | 'wagon'
  | 'van'
  | 'pickup';
export type Powertrain = 'gasoline' | 'diesel' | 'electric' | 'hybrid' | 'cng';
export type Transmission = 'manual' | 'automatic' | 'semi_automatic';
export type CarStatus =
  | 'active'
  | 'paused'
  | 'admin_paused'
  | 'lack_doc'
  | 'unavailable'
  | 'deactivated';

/** Car of a collection. */
export interface CarSummaryDto {
  brandName: string;
  modelName: string;
  year?: number | null;
  status: CarStatus;
  minimumRentalDays: number;
  ratingAvg?: number | null;
  dayPrice?: number | null;
  links: Links & { owner?: string; pictures?: string; cover?: string };
}

/** CarDto completo (lectura). */
export interface CarDto {
  plate: string;
  year?: number | null;
  powertrain: Powertrain;
  transmission: Transmission;
  type: CarType;
  status: CarStatus;
  description?: string | null;
  minimumRentalDays: number;
  ratingAvg?: number | null;
  brandName: string;
  modelName: string;
  createdAt: string;
  links: Links & { owner?: string; pictures?: string; cover?: string };
}
