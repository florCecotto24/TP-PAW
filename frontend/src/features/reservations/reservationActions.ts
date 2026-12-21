// Reglas de qué acciones puede ver/ejecutar cada lado según estado de la reserva.
// El server es la autoridad final (valida 403/409); esto es solo gating de UI.
import { sameResource } from '../../api/uri';
import type { ReservationDto } from './types';

export type Side = 'rider' | 'owner' | 'none';

/** Deriva el lado del usuario actual en la reserva comparando su URN con links.rider/owner. */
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
  /** Rider puede subir comprobante de pago (PENDING). */
  canUploadPayment: boolean;
  /** Owner puede subir comprobante de reintegro. */
  canUploadRefund: boolean;
  /** Rider: pending without a receipt and before its payment deadline (as the server allows). */
  canEditDates: boolean;
  /** Owner marca el auto como devuelto. */
  canMarkReturned: boolean;
  /** Rider or owner: pending without a receipt, or accepted before its start (as the server allows). */
  canCancel: boolean;
  /** Accepted, started or finished: the rider after endDate, the owner only after carReturned. */
  canReview: boolean;
}

const REVIEWABLE = new Set(['accepted', 'started', 'finished']);

/** Días de gracia para reseñar (espejo de {@code app.reservation.review-auto-skip-days}). */
export const REVIEW_AUTO_SKIP_DAYS = 15;

/** Estados cancelados en los que aplica la obligación de reintegro (espeja el MVC). */
const REFUNDABLE_CANCELLED = new Set(['cancelled_by_rider', 'cancelled_by_owner']);

/** Espeja {@code ReservationViewServiceImpl}: {@code nowUtc.isAfter(endDate)}. */
export function reservationPeriodEnded(
  reservation: Pick<ReservationDto, 'endDate'>,
  now: Date = new Date(),
): boolean {
  const end = Date.parse(reservation.endDate);
  return Number.isFinite(end) && now.getTime() > end;
}

/** Rider: ventana abierta desde endDate hasta endDate + REVIEW_AUTO_SKIP_DAYS. */
export function isRiderReviewWindowOpen(
  reservation: Pick<ReservationDto, 'endDate'>,
  now: Date = new Date(),
  windowDays: number = REVIEW_AUTO_SKIP_DAYS,
): boolean {
  if (windowDays < 1) return true;
  const end = Date.parse(reservation.endDate);
  if (!Number.isFinite(end)) return false;
  const deadline = end + windowDays * 24 * 60 * 60 * 1000;
  return now.getTime() < deadline;
}

/**
 * Owner: ventana desde carReturnedAt (o endDate si falta) hasta + REVIEW_AUTO_SKIP_DAYS.
 */
export function isOwnerReviewWindowOpen(
  reservation: Pick<ReservationDto, 'endDate' | 'carReturnedAt'>,
  now: Date = new Date(),
  windowDays: number = REVIEW_AUTO_SKIP_DAYS,
): boolean {
  if (windowDays < 1) return true;
  const startMs = Date.parse(reservation.carReturnedAt ?? reservation.endDate);
  if (!Number.isFinite(startMs)) return false;
  const deadline = startMs + windowDays * 24 * 60 * 60 * 1000;
  return now.getTime() < deadline;
}

export function availableActions(
  reservation: ReservationDto,
  side: Side,
  now: Date = new Date(),
): ReservationActions {
  const status = reservation.status;
  const isPending = status === 'pending';
  const isFinished = status === 'finished';
  const started = Date.parse(reservation.startDate);
  const beforeStart = Number.isFinite(started) && now.getTime() < started;
  const periodEnded = reservationPeriodEnded(reservation, now);
  // Comprobante ya subido (flags del server; los links de descarga son condicionales).
  const hasPaymentReceipt = reservation.hasPaymentReceipt === true;
  const hasRefundReceipt = reservation.hasRefundReceipt === true;
  const paymentDeadline = Date.parse(reservation.paymentProofDeadlineAt ?? '');
  const paymentDeadlinePassed = Number.isFinite(paymentDeadline) && now.getTime() > paymentDeadline;

  return {
    canUploadPayment: side === 'rider' && isPending && !hasPaymentReceipt,
    // El reintegro solo aplica si: el server marcó la obligación, la reserva
    // fue cancelada (no por falta de pago) y todavía no se subió el comprobante.
    // Mismo guard que el detalle de reserva.
    canUploadRefund:
      side === 'owner' &&
      reservation.paymentRefundRequired &&
      REFUNDABLE_CANCELLED.has(status) &&
      !hasRefundReceipt,
    canEditDates: side === 'rider' && isPending && !hasPaymentReceipt && !paymentDeadlinePassed,
    // owner && periodEnded && !carReturned. Server también exige
    // ACCEPTED|STARTED|FINISHED (incluye finished sin return para destrabar reseña).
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
      ((side === 'rider' && periodEnded && isRiderReviewWindowOpen(reservation, now)) ||
        (side === 'owner' &&
          reservation.carReturned === true &&
          isOwnerReviewWindowOpen(reservation, now))),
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
      Boolean(reservation.refundProofDeadlineAt) &&
      reservation.paymentRefundRequired &&
      REFUNDABLE_CANCELLED.has(reservation.status) &&
      reservation.hasRefundReceipt !== true,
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

/** Status que produce una cancelación según el lado. */
export function cancelStatusFor(side: Side): 'cancelled_by_rider' | 'cancelled_by_owner' {
  return side === 'owner' ? 'cancelled_by_owner' : 'cancelled_by_rider';
}
