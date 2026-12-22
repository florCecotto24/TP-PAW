package ar.edu.itba.paw.policy;

/** Business time windows for reservations. */
public interface ReservationTimingPolicy {

    int getPickupLeadHours();

    int getPaymentProofDeadlineHours();

    /** Hours for the owner to upload refund proof after a confirmed cancellation that requires reimbursement. */
    int getRefundProofDeadlineHours();

    /** Lead window for the pending payment-proof rider email. */
    int getPaymentProofReminderLeadHours();

    int getReturnReminderHoursBeforeCheckout();

    /** Inclusive wall-calendar billable days allowed for one reservation. */
    int getMaxBillableDaysPerReservation();

    /**
     * Grace window (days) after which the review auto-skip scheduler closes a stale review with a
     * null/commentless row. Rider window starts at the reservation {@code endDate}; owner window starts
     * at the moment the owner marked the car returned. A value less than 1 disables the auto-skip job.
     */
    int getReviewAutoSkipDays();

    /**
     * Days after the planned return ({@code endDate}) after which a started reservation whose owner never marked
     * the return is finished by the scheduler ({@code app.reservation.auto-finish-days-after-end}).
     */
    int getAutoFinishDaysAfterEnd();
}
