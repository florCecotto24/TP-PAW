// Which actions each side may see and run for the state of the reservation. The server has the last word
// (403/409); this only decides what the UI offers.
import { sameResource } from '../../api/uri';
import type { ReservationDto, ReservationStatus } from './types';

export type Side = 'rider' | 'owner' | 'none';

/** The side of the signed-in user in the reservation, comparing their URN with links.rider and links.owner. */
export function sideOf(reservation: ReservationDto, currentUserUri: string | null): Side {
  if (!currentUserUri) return 'none';
  if (sameResource(reservation.links.rider, currentUserUri)) return 'rider';
  if (sameResource(reservation.links.owner, currentUserUri)) return 'owner';
  return 'none';
}

/** URN of the other participant: the owner for the rider, the rider for the owner. */
export function otherParticipantUri(
  reservation: Pick<ReservationDto, 'links'>,
  side: Side,
): string | null {
  if (side === 'rider') return reservation.links.owner ?? null;
  if (side === 'owner') return reservation.links.rider ?? null;
  return null;
}

export interface ReservationActions {
  /** Rider: may upload the payment receipt (pending). */
  canUploadPayment: boolean;
  /** Owner: may upload the refund receipt. */
  canUploadRefund: boolean;
  /** Rider: pending without a receipt and before its payment deadline (as the server allows). */
  canEditDates: boolean;
  /** Owner: marks the car returned. */
  canMarkReturned: boolean;
  /** Rider or owner: pending without a receipt, or accepted before its start (as the server allows). */
  canCancel: boolean;
  /** Accepted, started or finished: the rider after endDate, the owner only after carReturned. */
  canReview: boolean;
}

const REVIEWABLE = new Set(['accepted', 'started', 'finished']);

/** Whether a refund may be owed in each state, as `Reservation.Status#mayOweRefund`: a new state must say so here. */
const MAY_OWE_REFUND: Record<ReservationStatus, boolean> = {
  pending: false,
  accepted: false,
  started: false,
  cancelled: false,
  cancelled_by_rider: true,
  cancelled_by_owner: true,
  cancelled_by_admin: true,
  cancelled_due_to_missing_payment_proof: false,
  finished: false,
};

/** The owner owes a refund and has not uploaded its receipt yet. */
export function isRefundPending(
  reservation: Pick<ReservationDto, 'status' | 'paymentRefundRequired' | 'hasRefundReceipt'>,
): boolean {
  return reservation.paymentRefundRequired
    && MAY_OWE_REFUND[reservation.status]
    && reservation.hasRefundReceipt !== true;
}

/** Whether the period is over: now is after endDate, as the server checks it. */
export function reservationPeriodEnded(
  reservation: Pick<ReservationDto, 'endDate'>,
  now: Date = new Date(),
): boolean {
  const end = Date.parse(reservation.endDate);
  return Number.isFinite(end) && now.getTime() > end;
}

/** Rider: the window runs from endDate for {@code windowDays} ({@code review.autoSkipDays} of the client config). */
export function isRiderReviewWindowOpen(
  reservation: Pick<ReservationDto, 'endDate'>,
  now: Date,
  windowDays: number,
): boolean {
  if (windowDays < 1) return true;
  const end = Date.parse(reservation.endDate);
  if (!Number.isFinite(end)) return false;
  const deadline = end + windowDays * 24 * 60 * 60 * 1000;
  return now.getTime() < deadline;
}

/** Owner: the window runs from carReturnedAt (endDate when missing) for {@code windowDays}. */
export function isOwnerReviewWindowOpen(
  reservation: Pick<ReservationDto, 'endDate' | 'carReturnedAt'>,
  now: Date,
  windowDays: number,
): boolean {
  if (windowDays < 1) return true;
  const startMs = Date.parse(reservation.carReturnedAt ?? reservation.endDate);
  if (!Number.isFinite(startMs)) return false;
  const deadline = startMs + windowDays * 24 * 60 * 60 * 1000;
  return now.getTime() < deadline;
}

/** {@code reviewWindowDays} is {@code review.autoSkipDays} of the client config. */
export function availableActions(
  reservation: ReservationDto,
  side: Side,
  now: Date,
  reviewWindowDays: number,
): ReservationActions {
  const status = reservation.status;
  const isPending = status === 'pending';
  const isFinished = status === 'finished';
  const started = Date.parse(reservation.startDate);
  const beforeStart = Number.isFinite(started) && now.getTime() < started;
  const periodEnded = reservationPeriodEnded(reservation, now);
  const hasPaymentReceipt = reservation.hasPaymentReceipt === true;
  const paymentDeadline = Date.parse(reservation.paymentProofDeadlineAt ?? '');
  const paymentDeadlinePassed = Number.isFinite(paymentDeadline) && now.getTime() > paymentDeadline;

  return {
    // A pending reservation with a receipt is one whose confirmation failed: the rider uploads again.
    canUploadPayment: side === 'rider' && isPending,
    // A refund is owed only when the server flagged it, the reservation was cancelled (not for lack of
    // payment) and the receipt is not uploaded yet. Same guard as the reservation detail.
    canUploadRefund:
      side === 'owner' && isRefundPending(reservation),
    canEditDates: side === 'rider' && isPending && !hasPaymentReceipt && !paymentDeadlinePassed,
    // owner && periodEnded && !carReturned. The server also requires accepted, started or finished
    // (finished without a return included, so the owner's review can open).
    canMarkReturned:
      side === 'owner' &&
      !reservation.carReturned &&
      periodEnded &&
      (status === 'accepted' || status === 'started' || isFinished),
    // Mirrors ReservationWorkflowServiceImpl.cancelReservationAsParticipant.
    canCancel:
      side !== 'none' &&
      ((isPending && !hasPaymentReceipt) || (status === 'accepted' && beforeStart)),
    // Mirrors ReviewServiceImpl, including the review-auto-skip-days window.
    canReview:
      REVIEWABLE.has(status) &&
      ((side === 'rider' && periodEnded && isRiderReviewWindowOpen(reservation, now, reviewWindowDays)) ||
        (side === 'owner' &&
          reservation.carReturned === true &&
          isOwnerReviewWindowOpen(reservation, now, reviewWindowDays))),
  };
}

export interface VisibleDeadlines {
  payment: boolean;
  refund: boolean;
}

export function visibleDeadlines(
  reservation: Pick<
    ReservationDto,
    | 'status'
    | 'hasPaymentReceipt'
    | 'hasRefundReceipt'
    | 'paymentRefundRequired'
    | 'paymentProofDeadlineAt'
    | 'refundProofDeadlineAt'
  >,
): VisibleDeadlines {
  return {
    payment:
      Boolean(reservation.paymentProofDeadlineAt) &&
      reservation.status === 'pending' &&
      reservation.hasPaymentReceipt !== true,
    refund:
      Boolean(reservation.refundProofDeadlineAt) && isRefundPending(reservation),
  };
}

// Mirrors ReservationJpaDao.updateParticipantCancellationWithRefundMeta: a refund is owed iff paid, whoever cancels.
export function cancelRefundNotice(
  reservation: Pick<ReservationDto, 'hasPaymentReceipt'>,
  side: Side,
): 'rider' | 'owner' | null {
  if (reservation.hasPaymentReceipt !== true || side === 'none') return null;
  return side;
}

/** The status a cancellation leaves, by side. */
export function cancelStatusFor(side: Side): 'cancelled_by_rider' | 'cancelled_by_owner' {
  return side === 'owner' ? 'cancelled_by_owner' : 'cancelled_by_rider';
}
