package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.models.dto.reservation.PaymentConfirmation;
import ar.edu.itba.paw.models.dto.reservation.ReceiptAttachment;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;

/** Reservations, overlap checks, analytics, and mail-claim flags. */
public interface ReservationDao {

    /** Returns true if any blocking reservation for the car overlaps the given range. */
    boolean hasActiveOverlapByCar(long carId, OffsetDateTime startDate, OffsetDateTime endDate);

    /**
     * Same overlap query as {@link #hasActiveOverlapByCar}, but ignoring the reservation whose id matches
     * {@code excludingReservationId}. Used by the rider-side "edit pending reservation period" flow so the
     * reservation being edited does not collide against its own current dates.
     */
    boolean hasActiveOverlapByCarExcluding(
            long carId, OffsetDateTime startDate, OffsetDateTime endDate, long excludingReservationId);

    /** Blocking reservations ({@code pending}, {@code accepted}, {@code started}) for a car. */
    List<BlockingReservationProjection> findBlockingByCarId(long carId);

    /** Whether the car has a {@code pending}, {@code accepted} or {@code started} reservation. One {@code COUNT} query. */
    boolean hasBlockingByCarId(long carId);

    /** Whether the car has a {@code pending} reservation, still waiting for its payment. One {@code COUNT} query. */
    boolean hasPendingByCarId(long carId);

    /**
     * Batch variant of {@link #findBlockingByCarId} for many cars at once: same {@code pending},
     * {@code accepted}, {@code started} status filter, scoped to {@code carIds}. The caller is
     * responsible for grouping the rows by {@link BlockingReservationProjection#getCarId()} as needed. Returns an
     * empty list when {@code carIds} is null or empty.
     */
    List<BlockingReservationProjection> findBlockingByCarIds(Collection<Long> carIds);

    /**
     * Blocking reservations for {@code carId} whose date range intersects {@code [from, to]} (UTC,
     * exclusive end is normalised by the implementation). Used by the owner availability-edit flow to
     * decide whether withdrawing a set of days would conflict with already-active reservations.
     */
    List<BlockingReservationProjection> findBlockingByCarIdInRange(long carId, OffsetDateTime from, OffsetDateTime to);

    /**
     * Creates a reservation for a car. Sets {@code car_id} only.
     */
    Reservation createReservationForCar(
            long riderId,
            long carId,
            OffsetDateTime startDate,
            OffsetDateTime endDate,
            Reservation.Status status,
            BigDecimal totalPrice,
            OffsetDateTime paymentProofDeadlineAt);

    /**
     * Payment-proof deadline sweep: cancels only when the row is still {@link Reservation.Status#PENDING},
     * the deadline has passed and no receipt was stored. Returns 0 otherwise.
     */
    int cancelPendingMissingPaymentProofIfEligible(long reservationId, OffsetDateTime now);

    /**
     * Payment-proof deadline sweep: accepts a row still {@link Reservation.Status#PENDING} whose deadline has
     * passed with a receipt stored in time, which the rider did not confirm. Returns 0 otherwise.
     */
    int acceptPendingWithPaymentReceiptPastDeadline(long reservationId, OffsetDateTime now);

    /**
     * Stores {@code storedFileId} as the payment receipt of a {@link Reservation.Status#PENDING} reservation of
     * {@code riderId} whose deadline has not passed, in place of any earlier one, under the row lock.
     * The status does not change.
     */
    ReceiptAttachment attachPaymentReceipt(long reservationId, long riderId, long storedFileId, OffsetDateTime now);

    /**
     * Moves a {@link Reservation.Status#PENDING} reservation of {@code riderId} to
     * {@link Reservation.Status#ACCEPTED} when it has a payment receipt and its deadline has not passed,
     * deciding on the locked row.
     */
    PaymentConfirmation acceptWithPaymentReceipt(long reservationId, long riderId, OffsetDateTime now);

    /**
     * Loads a reservation by id with rider/car/owner/catalog {@code JOIN FETCH}ed so mail composers
     * and REST mapping can navigate the graph after the persistence session closes
     * (e.g. payment-proof sweep: cancel in {@code REQUIRES_NEW}, then enqueue email outside that TX).
     */
    Optional<Reservation> getReservationById(long id);

    /**
     * The reservation already in the persistence context, without a query; otherwise reads it with the same
     * associations as {@link #getReservationById}. A copy loaded earlier keeps the associations it came with, so
     * a caller that navigates them after the session closes uses {@link #getReservationById}.
     */
    Optional<Reservation> findReservationReusingLoaded(long id);

    Optional<Reservation> getOwnerReservationById(long ownerId, long reservationId);

    /**
     * Whether {@code riderId} has any reservation (any status) for {@code carId}.
     * Used so reservation riders can follow hypermedia {@code links.car} even when the car is
     * no longer publicly readable.
     */
    boolean existsByRiderIdAndCarId(long riderId, long carId);

    /**
     * Whether a reservation has one of these users as rider and the other as the car's owner. A cancelled one counts
     * only when its payment has to be refunded.
     */
    boolean existsBetweenUsers(long userId, long otherUserId);

    Page<ReservationCard> getRiderReservationCards(ReservationSearchCriteria criteria);

    /**
     * Ids of {@link Reservation.Status#ACCEPTED} rows whose pickup {@code start_date} is on or before
     * {@code now} (UTC). Used by the scheduled job that transitions confirmed rentals to
     * {@link Reservation.Status#STARTED} once pickup time is reached.
     */
    List<Long> findAcceptedReservationIdsWithStartOnOrBefore(OffsetDateTime now);

    /**
     * When the row is still {@link Reservation.Status#ACCEPTED} and {@code startDate <= now}, sets
     * {@link Reservation.Status#STARTED} via dirty checking. Returns 0 if the row is absent, already
     * started, or pickup is still in the future.
     */
    int transitionAcceptedToStartedIfDue(long reservationId, OffsetDateTime now);

    /**
     * Ids of {@link Reservation.Status#STARTED} rows whose planned return ({@code end_date}) is on or before
     * {@code cutoff}, oldest return first. Used by the scheduled job that finishes trips nobody closed.
     */
    List<Long> findStartedReservationIdsWithEndOnOrBefore(OffsetDateTime cutoff);

    /**
     * When the locked row is still {@link Reservation.Status#STARTED} and its {@code endDate} is on or before
     * {@code cutoff}, sets {@link Reservation.Status#FINISHED}. The return stays unmarked: only the owner says
     * the car came back. Returns 0 if the row is absent, no longer started, or not yet due.
     */
    int finishStartedIfOverdue(long reservationId, OffsetDateTime cutoff, OffsetDateTime now);

    Page<ReservationCard> getOwnerReservationCards(ReservationSearchCriteria criteria);

    int updateReservationStatus(long reservationId, Reservation.Status status);

    /**
     * Rider-driven edit of a pending unpaid reservation: replaces the rental period and total price through
     * dirty checking on the managed {@link Reservation} entity. The payment-proof deadline is kept: editing
     * must not extend the hold. Returns 0 when the row does not exist, is not owned by {@code riderId}, has
     * already attached a payment receipt, has left the {@link Reservation.Status#PENDING} state or its
     * payment-proof deadline has passed — in any of those cases the row is left untouched.
     */
    int updateRiderPendingReservationPeriod(
            long reservationId,
            long riderId,
            OffsetDateTime newStartDate,
            OffsetDateTime newEndDate,
            BigDecimal newTotalPrice);

    /**
     * Sets {@code car_returned} and stamps {@code car_returned_at} on an ended reservation of a car of
     * {@code ownerUserId}; the status does not change. Returns 0 when the reservation does not qualify.
     */
    int markCarReturned(long reservationId, long ownerUserId);

    /** Locks the reservation row until the transaction ends and re-reads it. */
    void lockReservation(long reservationId);

    /**
     * Sets {@code return_reminder_email_sent} if still false and the reservation is still accepted or started;
     * returns rows updated (0 or 1).
     */
    int claimReturnReminderEmailSent(long reservationId);

    /**
     * Sets {@code pickup_reminder_email_sent} if still false and the reservation is still accepted; returns rows
     * updated (0 or 1).
     */
    int claimPickupReminderEmailSent(long reservationId);

    /**
     * Sets {@code return_checkout_email_sent} if still false, the reservation is still accepted or started and
     * the car was not returned; returns rows updated (0 or 1).
     */
    int claimReturnCheckoutEmailSent(long reservationId);

    /**
     * Sets {@code rider_review_invite_email_sent} if still false, the reservation was not cancelled and the rider
     * has not reviewed it; returns rows updated (0 or 1).
     */
    int claimRiderReviewInviteEmailSent(long reservationId);

    /**
     * Sets {@code pending_paymentproof_email_sent} if still false and the reservation is still pending without a
     * receipt; returns rows updated (0 or 1).
     */
    int claimPendingPaymentProofEmailSent(long reservationId);

    /**
     * Participant cancellation of a receipt-less PENDING or a not-yet-started ACCEPTED reservation. Whether the
     * rider must be refunded is decided here, on the locked row (a payment receipt is attached), so a payment
     * that arrived after the caller loaded the reservation is not lost. {@code refundProofDeadlineIfPaid} is
     * stored only when a refund is required. Returns 0 when the row is absent or no longer cancellable.
     */
    int updateParticipantCancellationWithRefundMeta(
            long reservationId,
            Reservation.Status cancelledStatus,
            OffsetDateTime refundProofDeadlineIfPaid);

    /**
     * Admin car-pause cascade: cancels a PENDING or not-yet-started ACCEPTED reservation as
     * {@code cancelled_by_admin}. One past its pickup, or STARTED, is left alone: the car is already with the
     * rider, and the trip ends as usual.
     * The refund obligation is decided on the locked row (a payment receipt is attached), and
     * {@code refundProofDeadlineIfPaid} is stored only when a refund is required. Returns 0 otherwise.
     */
    int applyAdminCarPauseCancellation(long reservationId, OffsetDateTime refundProofDeadlineIfPaid);

    /**
     * The PENDING and ACCEPTED reservations of {@code carId}, which an admin pause may cancel, by id, with the
     * rider, the car, its owner, model and brand fetched for the cancellation mails.
     */
    List<Reservation> findReservationsCancelledByAdminPause(long carId);

    /**
     * Stores {@code storedFileId} as the refund receipt of a cancelled reservation of a car of
     * {@code ownerUserId} that owes a refund, in place of any earlier one, under the row lock.
     */
    ReceiptAttachment attachRefundReceipt(long reservationId, long ownerUserId, long storedFileId, OffsetDateTime now);

    /**
     * Sets {@code pending_refund_email_sent} if still false and the cancelled reservation still owes its
     * refund receipt; returns rows updated (0 or 1).
     */
    int claimPendingRefundEmailSent(long reservationId);

    /**
     * Whether {@code userId}, as rider or as car owner, takes part in a reservation that is still running
     * (PENDING, ACCEPTED or STARTED) or in a cancelled one whose refund receipt is still missing. Such an
     * account cannot be deleted. One {@code COUNT} query.
     */
    boolean hasActiveReservationsOrPendingRefunds(long userId);

    /**
     * Admin-only: paginated reservation cards across the whole system, with the same filters/sort
     * as rider/owner hubs ({@link ReservationSearchCriteria}).
     */
    Page<ReservationCard> findAllReservationCards(ReservationSearchCriteria criteria);

    /** Single card projection for teaser reads ({@code GET /reservations/{id}} with summary MIME). */
    Optional<ReservationCard> findReservationCardById(long reservationId);
}
