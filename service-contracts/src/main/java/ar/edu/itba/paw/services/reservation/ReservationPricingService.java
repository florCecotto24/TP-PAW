package ar.edu.itba.paw.services.reservation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.CarAvailability;

/**
 * Pricing, date math, configurable timing policy getters, and rider-side validation guards
 * for the reservation flow. Separated from {@link ReservationWorkflowService} so the submit
 * and edit endpoints can re-use the exact same validations without duplicating the
 * underlying calendar / billable-day math.
 *
 * Validation methods throw {@link ar.edu.itba.paw.exception.reservation.RiderReservationException}
 * with the appropriate {@link ar.edu.itba.paw.exception.MessageKeys} when the rider input
 * violates the rule, and {@link ar.edu.itba.paw.exception.reservation.ReservationNotFoundException} when
 * the car does not exist.
 */
public interface ReservationPricingService {

    /**
     * Per-day pricing plan for a reservation: the accumulated total, the distinct set of
     * winning availability ids in their first appearance order, and the availability that
     * covers the pickup day. The workflow service uses these to persist the reservation and
     * its covering availability bridge in one shot.
     */
    record ReservationPlan(
            BigDecimal total,
            LinkedHashSet<Long> coveringAvailabilityIds,
            CarAvailability firstDayAvailability) {
    }

    // ---------------------------------------------------------------------------------------
    // Timing policy
    // ---------------------------------------------------------------------------------------

    /** Minimum hours between "now" and the pickup. */
    int getConfiguredPickupLeadHours();

    /** Hours to upload payment proof after creating a pending reservation. */
    int getConfiguredPaymentProofDeadlineHours();

    /** Hours for the owner to upload refund proof after a confirmed cancellation requiring reimbursement. */
    int getConfiguredRefundProofDeadlineHours();

    /** Hours before {@code end_date} to email the rider to return the vehicle. */
    int getConfiguredReturnReminderHoursBeforeCheckout();

    // ---------------------------------------------------------------------------------------
    // Pricing / day math
    // ---------------------------------------------------------------------------------------

    /**
     * Normalizes a client-supplied total string (digits and optional single decimal point);
     * empty when invalid.
     */
    Optional<String> normalizeClientReservationTotal(String reservationTotal);

    /**
     * Formatted total for UI when {@code carId} and wall-local range parse; uses car
     * availability day price. Applies the same calendar, availability, billable-day, and overlap
     * guards as {@link ReservationWorkflowService#submitRiderReservationByCar} before pricing.
     */
    Optional<String> reservationTotalDisplayByCar(Long carId, String fromDateTime, String untilDateTime);

    /**
     * Same as {@link #reservationTotalDisplayByCar(Long, String, String)}; when {@code availabilityId}
     * is non-null the interval must fit inside that availability row.
     */
    Optional<String> reservationTotalDisplayByCar(
            Long carId, Long availabilityId, String fromDateTime, String untilDateTime);

    /**
     * Shared calendar / availability / billable-day guards for rider quote and submit flows.
     * Does not check rider identity, documentation, payment details, or overlap.
     */
    void validateRiderReservationPricingInterval(
            long carId,
            Long availabilityId,
            OffsetDateTime startDate,
            OffsetDateTime endDate,
            int minimumRentalDays);

    /** Inclusive billable rental days from pickup/return instants in the wall zone. */
    long calculateBillableDays(OffsetDateTime startDate, OffsetDateTime endDate);

    /**
     * Day-by-day pricing plan for a reservation: for each wall-calendar day in
     * {@code [firstBillableDay, lastBillableDay]}, picks the {@code OFFERED} availability of
     * the car that wins by latest {@code createdAt}. Returns empty when any day lacks an
     * effective offered availability.
     */
    Optional<ReservationPlan> planReservationByCar(long carId, LocalDate firstBillableDay, LocalDate lastBillableDay);

    // ---------------------------------------------------------------------------------------
    // Rider input validations (throw on violation)
    // ---------------------------------------------------------------------------------------

    /** Rejects pickup days strictly before today in the wall zone. */
    void validateWallPickupDateNotBeforeToday(OffsetDateTime startDate);

    /** Rejects pickups that do not honour the configured lead-time policy. */
    void validatePickupAtLeastConfiguredLeadAhead(OffsetDateTime startDate);

    /**
     * When the car is handed over on {@code day}: at the check-in time of the availability in force that day.
     *
     * @throws ar.edu.itba.paw.exception.reservation.RiderReservationException when the day is not offered
     */
    OffsetDateTime pickupAt(long carId, LocalDate day);

    /**
     * When the car is given back on {@code day}: at the check-out time of the availability in force that day.
     *
     * @throws ar.edu.itba.paw.exception.reservation.RiderReservationException when the day is not offered
     */
    OffsetDateTime returnAt(long carId, LocalDate day);

    /**
     * Defensive check against tampered submissions: the wall-time component of
     * {@code startDate} must equal the {@code checkInTime} of the effective availability for
     * the pickup day, and the wall-time component of {@code endDate} must equal the
     * {@code checkOutTime} of the effective availability for the return day.
     */
    void validateHandoverTimesMatchEffectiveAvailability(long carId, OffsetDateTime startDate, OffsetDateTime endDate);

    /**
     * Whether every day in the interval is covered by an {@code OFFERED} availability of
     * {@code carId}. When {@code availabilityId} is non-null, the entire interval must fit
     * inside that single availability row.
     */
    boolean reservationIntervalFitsCarAvailability(
            long carId, Long availabilityId, OffsetDateTime startDate, OffsetDateTime endDate);
}
