// Types of the admin feature, from openapi.yaml. PATCH and DELETE go to `links.self`.

import type { Links } from '../../api/types';
import type { MessageAttachmentDto } from '../reservations/types';
import { lastPathSegment } from '../../api/uri';

export type { UserDto } from '../../api/types';

// Domain enums that the admin views use

export type CarStatus =
  | 'active'
  | 'paused'
  | 'admin_paused'
  | 'lack_doc'
  | 'unavailable'
  | 'deactivated';

export type CarType =
  | 'sedan'
  | 'hatchback'
  | 'suv'
  | 'coupe'
  | 'convertible'
  | 'wagon'
  | 'van'
  | 'pickup';

export type ReservationStatus =
  | 'pending'
  | 'accepted'
  | 'started'
  | 'cancelled'
  | 'cancelled_by_rider'
  | 'cancelled_by_owner'
  | 'cancelled_due_to_missing_payment_proof'
  | 'finished';

// --- DTOs (lectura) ---------------------------------------------------------

export interface CarDto {
  plate: string;
  year?: number | null;
  powertrain?: string;
  transmission?: string;
  type?: CarType;
  status: CarStatus;
  description?: string | null;
  minimumRentalDays?: number;
  ratingAvg?: number | null;
  brandName: string;
  modelName: string;
  createdAt?: string;
  links: Links;
}

export interface ReservationSummaryDto {
  startDate: string;
  endDate: string;
  status: ReservationStatus;
  totalPrice: number;
  brandName: string;
  modelName: string;
  links: Links;
}

export interface ReservationDto {
  startDate: string;
  endDate: string;
  status: ReservationStatus;
  totalPrice: number;
  carReturned?: boolean;
  createdAt?: string;
  links: Links;
}

/** A message of a reservation chat. The name of the sender comes with it, and `links.sender` is the user. */
export interface MessageDto {
  senderForename?: string;
  senderSurname?: string;
  /** The sender deleted their account: the names are placeholders (show a translated label). */
  senderDeleted?: boolean;
  body: string;
  createdAt?: string;
  seen?: boolean;
  hasAttachment?: boolean;
  attachment?: MessageAttachmentDto | null;
  links: Links; // self, reservation, sender, attachment?
}

export interface BrandDto {
  name: string;
  validated: boolean;
  links: Links; // self, models
}

export interface ModelDto {
  name: string;
  type?: CarType;
  brandName?: string;
  validated: boolean;
  links: Links; // self, brand, price-insight
}

/** A pending brand with its pending models. */
export interface PendingBrandGroup {
  brand: BrandDto;
  models: ModelDto[];
}

// --- Helpers ----------------------------------------------------------------

/** The id of a `self` URN ("/users/42" is "42"), or an empty string. */
export function idFromSelf(links: Links | undefined): string {
  const self = links?.self;
  if (!self) return '';
  return lastPathSegment(self);
}
