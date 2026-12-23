// API contract types of the reservations area (from openapi.yaml). The DTOs are hypermedia: no ids of their
// own, navigation through `links`.
import type { Links } from '../../api/types';

/** The states of a reservation (openapi: ReservationStatus). */
export type ReservationStatus =
  | 'pending'
  | 'accepted'
  | 'started'
  | 'cancelled'
  | 'cancelled_by_rider'
  | 'cancelled_by_owner'
  | 'cancelled_by_admin'
  | 'cancelled_due_to_missing_payment_proof'
  | 'finished';

/**
 * Reservation summary for the lists (the user's reservations, the admin list).
 */
export interface ReservationSummaryDto {
  startDate: string;
  endDate: string;
  status: ReservationStatus;
  totalPrice: number;
  brandName: string;
  modelName: string;
  links: Links;
}

/**
 * A reservation, in full. `links` holds self, car, availability (pickup place and times), rider, owner, messages, reviews, payment-receipt and
 * refund-receipt; the client follows them and never builds them.
 */
export interface ReservationDto {
  startDate: string; // date-time UTC
  endDate: string; // date-time UTC
  status: ReservationStatus;
  totalPrice: number;
  carReturned: boolean;
  /** When the car was returned (UTC); the owner's review window starts then. */
  carReturnedAt?: string | null;
  paymentProofDeadlineAt?: string | null;
  refundProofDeadlineAt?: string | null;
  paymentRefundRequired: boolean;
  hasPaymentReceipt?: boolean;
  hasRefundReceipt?: boolean;
  createdAt: string;
  links: Links;
}

/** The period a reservation was priced with: pickup place and times. Only the private view has the number. */
export interface PickupPeriodDto {
  startPointStreet: string;
  startPointNumber?: string | null;
  checkInTime: string; // "HH:mm"
  checkOutTime: string; // "HH:mm"
  links: Links;
}

/** Body that creates a reservation (POST /reservations). */
export interface ReservationCreateDto {
  carUri: string;
  availabilityUri: string;
  startDate: string;
  endDate: string;
}

/**
 * Body of PATCH /reservations/{id}: one action per request (confirm the payment, cancel,
 * mark the car returned or move the dates of an unpaid PENDING reservation).
 */
export interface ReservationPatchDto {
  status?: ReservationStatus;
  carReturned?: true;
  startDate?: string;
  endDate?: string;
}

/** The file attached to a chat message, which `links.attachment` of the message serves. */
export interface MessageAttachmentDto {
  fileName: string;
  contentType: string;
  sizeBytes: number;
  kind: 'IMAGE' | 'PDF' | 'DOCUMENT' | 'VIDEO' | 'GENERIC';
}

/**
 * A chat message of a reservation. `links`: self, reservation, sender and attachment (when there is one).
 * The sender's name comes inline, which saves a GET.
 */
export interface MessageDto {
  senderForename: string;
  senderSurname: string;
  /** The sender deleted their account: the names are placeholders (show a translated label). */
  senderDeleted: boolean;
  body: string;
  createdAt: string;
  seen: boolean;
  hasAttachment: boolean;
  attachment?: MessageAttachmentDto | null;
  links: Links;
}

/**
 * A review of a reservation, at most one per side (reservation and madeByRider).
 * `links`: self, reservation, car, author and image (when there is one).
 */
export interface ReviewDto {
  rating?: number | null;
  comment?: string | null;
  madeByRider: boolean;
  createdAt: string;
  links: Links;
}
