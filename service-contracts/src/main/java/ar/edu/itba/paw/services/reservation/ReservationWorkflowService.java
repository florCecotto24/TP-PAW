package ar.edu.itba.paw.services.reservation;


import java.util.Optional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;

/**
 * Mutating reservation lifecycle: rider submissions, rider-driven edits of unpaid pending
 * reservations, participant-driven and automatic cancellations, and owner confirmation that
 * the vehicle was returned. Pricing math, validations, and the timing-policy getters live in
 * {@link ReservationPricingService}; lookups in {@link ReservationQueryService}; receipt
 * uploads, refund tracking, and the payment-side scheduled jobs in
 * {@link ReservationPaymentService}.
 */
public interface ReservationWorkflowService {

    /**
     * Rider reservation from the web form: validate {@code riderId}, car/dates/availability,
     * then create the reservation.
     *
     * @throws ar.edu.itba.paw.exception.reservation.RiderReservationException for invalid dates or
     *         times (message key in {@link ar.edu.itba.paw.exception.MessageKeys})
     * @throws ar.edu.itba.paw.exception.reservation.ReservationNotFoundException when the car or the
     *         rider does not exist
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the rider or
     *         the owner is blocked, the rider owns the car or lacks the documents to reserve
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when the car is not
     *         ACTIVE or the interval overlaps existing reservations
     */
    Reservation submitRiderReservationByCar(
            long riderId,
            long carId,
            Long availabilityId,
            String fromDateTime,
            String untilDateTime);

    /**
     * Rider-driven edit of the rental period of an unpaid pending reservation. Re-validates
     * the new window like a fresh submission and keeps the payment-proof deadline. Each end is a
     * wall date-time or only its day ({@code yyyy-MM-dd}), which takes the handover time the owner
     * offers for it now: the one the reservation was made with may have changed since.
     */
    Reservation editPendingReservationByRider(
            long riderId,
            long reservationId,
            String fromDateTime,
            String untilDateTime);

    /**
     * Cancels the reservations on {@code carId} that have not started when an admin pauses the listing.
     * Pending and accepted rows become {@code cancelled_by_owner}; refund metadata applies when a payment
     * receipt was already uploaded. A started reservation is left to end as usual.
     */
    void cancelBlockingReservationsForAdminCarPause(long carId);

    /**
     * Rider or owner may cancel {@code PENDING} without payment receipt, or either may cancel
     * {@code ACCEPTED} before pickup. Confirmed cancellations with a prior payment receipt
     * require the owner to upload a refund proof (handled via {@link ReservationPaymentService}).
     */
    Optional<Reservation> cancelReservationAsParticipant(long userId, long reservationId);

    /**
     * Role-scoped variant of {@link #cancelReservationAsParticipant(long, long)} that performs
     * the access pre-check internally and signals failure with typed domain exceptions instead
     * of {@link Optional}.
     *
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the
     *         reservation does not exist or the user is not a participant under {@code viewerRole}
     * @throws ar.edu.itba.paw.exception.reservation.ReservationCancelNotAllowedException when the
     *         reservation exists and the viewer has access but the state does not allow cancel
     */
    Reservation cancelReservationAsParticipantScoped(
            long viewerUserId, long reservationId, ReservationParticipantRole viewerRole);

    /**
     * Owner confirms vehicle returned after checkout; irreversible. When both return and
     * payment approval hold, {@code status} becomes {@code finished}, otherwise
     * {@code accepted}/{@code started}.
     */
    void markCarReturnedByOwner(long ownerUserId, long reservationId);

    /**
     * Applies all fields present in a {@code PATCH /reservations/{id}} body inside one transaction.
     * {@code status}, when non-null, is {@link Reservation.Status#ACCEPTED} (the rider confirms the payment
     * with the receipt already stored), {@link Reservation.Status#CANCELLED_BY_RIDER} or
     * {@link Reservation.Status#CANCELLED_BY_OWNER}.
     *
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when someone other than
     *         the rider sends {@link Reservation.Status#ACCEPTED}
     * @throws ar.edu.itba.paw.exception.reservation.ReservationCancelNotAllowedException when
     *         {@code status} is another lifecycle value
     */
    Reservation patchReservation(
            long viewerUserId,
            long reservationId,
            Reservation.Status status,
            Boolean carReturned,
            String fromDateTimeWall,
            String untilDateTimeWall);
}
