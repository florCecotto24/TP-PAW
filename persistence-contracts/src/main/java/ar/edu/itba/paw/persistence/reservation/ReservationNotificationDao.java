package ar.edu.itba.paw.persistence.reservation;

import java.time.OffsetDateTime;
import java.util.List;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** Reservations due for a scheduled email or an automatic step (pickup and return reminders, review invites and auto-skips, payment and refund proof reminders). The matching "claim" writes, which lock the row, stay in {@link ReservationDao}. */
public interface ReservationNotificationDao {

    List<Reservation> getReminderReservations(final OffsetDateTime from, final OffsetDateTime to);

    List<Reservation> findPendingPaymentPastDeadline(OffsetDateTime now);

    List<Reservation> findReservationsForReturnReminderEmail(OffsetDateTime now, int hoursBeforeCheckout);

    List<Reservation> findReservationsForReturnCheckoutEmail(OffsetDateTime now);

    List<Reservation> findReservationsForRiderReviewInviteEmail(OffsetDateTime now);

    /**
     * Reservations whose rental period ({@code end_date}) ended at or before {@code endDateCutoff}, with no
     * rider-side review yet. Used by the review auto-skip scheduler to insert a "skipped" review row after
     * a configurable grace window. Only statuses that allow a rider review ({@code accepted},
     * {@code started}, {@code finished}) are considered.
     */
    List<Reservation> findReservationsForRiderReviewAutoSkip(OffsetDateTime now, OffsetDateTime endDateCutoff);

    /**
     * Reservations whose car was marked returned at or before {@code carReturnedAtCutoff}, with no
     * owner-side review yet. Used by the review auto-skip scheduler. Only statuses where the owner form
     * is visible ({@code accepted}, {@code started}, {@code finished}) are considered.
     */
    List<Reservation> findReservationsForOwnerReviewAutoSkip(OffsetDateTime now, OffsetDateTime carReturnedAtCutoff);

    /**
     * Finds reservations with a payment proof deadline within 2 hours from now,
     * payment not yet approved, and email not yet sent.
     */
    List<Reservation> findReservationsWithDuePendingPaymentProof(OffsetDateTime now);

    List<Reservation> findReservationsWithDuePendingRefundProof(OffsetDateTime now);
}
