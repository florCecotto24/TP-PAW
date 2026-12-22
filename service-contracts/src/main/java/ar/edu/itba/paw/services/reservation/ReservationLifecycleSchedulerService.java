package ar.edu.itba.paw.services.reservation;

import ar.edu.itba.paw.models.dto.reservation.CarEarningsSummary;

/**
 * Scheduled jobs and per-car analytics that depend on reservation data but are not part of
 * the rider-facing lifecycle. Specifically:
 *
 * <ul>
 *   <li>Return reminder / return checkout / rider review invite emails.</li>
 *   <li>Auto-skipping stale rider and owner reviews.</li>
 *   <li>The car detail dashboard counters: status counts, earnings, days rented,
 *       reservations this month, and the next active reservation date.</li>
 * </ul>
 *
 * Payment / refund reminders and the refund-overdue sweep live in
 * {@link ReservationPaymentService}.
 */
public interface ReservationLifecycleSchedulerService {

    /** Scheduled job: reminder email to the rider the day before pickup. */
    int dispatchReservationReminderEmails();

    /** Scheduled job: reminder email to return the car. Returns the number of emails queued. */
    int dispatchReturnReminderEmails();

    /** Scheduled job: email at checkout if the car was not marked returned. Returns the number of emails queued. */
    int dispatchReturnCheckoutEmails();

    /** Scheduled job: invite the rider to leave an optional review after the rental period. Returns the number of emails queued. */
    int dispatchRiderReviewInviteEmails();

    /**
     * Scheduled job: closes stale reviews by inserting a null/commentless "skipped" review row.
     * Window length is {@code app.reservation.review-auto-skip-days} (less than 1 disables the job).
     */
    int dispatchReviewAutoSkips();

    /**
     * Scheduled job: marks confirmed ({@code accepted}) reservations as {@code started} once pickup time is reached.
     */
    int transitionAcceptedReservationsToStarted();

    /**
     * Scheduled job: finishes the {@code started} reservations whose planned return passed more than
     * {@code app.reservation.auto-finish-days-after-end} days ago, so a trip nobody closed stops holding the
     * accounts and the car. The return stays unmarked: the owner can still mark it to open their review.
     */
    int finishOverdueStartedReservations();

    /**
     * Aggregated earnings and reservation counts of the car, for its owner's dashboard.
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when the car does not exist
     */
    CarEarningsSummary getCarEarningsSummary(long carId);
}
