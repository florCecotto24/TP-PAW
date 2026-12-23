package ar.edu.itba.paw.services.reservation;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.models.util.time.BillableDays;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;

import ar.edu.itba.paw.services.car.CarAvailabilityService;
/**
 * Pricing, day math, and rider-side validation guards. Shared by submit and edit flows in
 * {@link ReservationWorkflowServiceImpl} so the same calendar / billable-day math is applied
 * in both entry points.
 */
@Service
public class ReservationPricingServiceImpl implements ReservationPricingService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReservationPricingServiceImpl.class);

    private final CarAvailabilityService carAvailabilityService;
    private final ReservationTimingPolicy reservationTimingPolicy;
    private final Clock clock;

    @Autowired
    public ReservationPricingServiceImpl(
            final CarAvailabilityService carAvailabilityService,
            final ReservationTimingPolicy reservationTimingPolicy,
            final Clock clock) {
        this.carAvailabilityService = carAvailabilityService;
        this.reservationTimingPolicy = reservationTimingPolicy;
        this.clock = clock;
    }

    // ---------------------------------------------------------------------------------------
    // Timing policy
    // ---------------------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public int getConfiguredPickupLeadHours() {
        return reservationTimingPolicy.getPickupLeadHours();
    }

    @Override
    @Transactional(readOnly = true)
    public int getConfiguredPaymentProofDeadlineHours() {
        return reservationTimingPolicy.getPaymentProofDeadlineHours();
    }

    @Override
    @Transactional(readOnly = true)
    public int getConfiguredRefundProofDeadlineHours() {
        return reservationTimingPolicy.getRefundProofDeadlineHours();
    }

    private int getConfiguredMaxReservationBillableDays() {
        return reservationTimingPolicy.getMaxBillableDaysPerReservation();
    }

    // ---------------------------------------------------------------------------------------
    // Pricing / day math
    // ---------------------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public void validateRiderReservationPricingInterval(
            final long carId,
            final Long availabilityId,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final int minimumRentalDays) {
        validateWallPickupDateNotBeforeToday(startDate);
        validatePickupAtLeastConfiguredLeadAhead(startDate);
        if (!reservationIntervalFitsCarAvailability(carId, availabilityId, startDate, endDate)) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_OUTSIDE_AVAILABILITY);
        }
        validateHandoverTimesMatchEffectiveAvailability(carId, startDate, endDate);
        final long billableDays = calculateBillableDays(startDate, endDate);
        final int maxBillableDays = getConfiguredMaxReservationBillableDays();
        if (billableDays > maxBillableDays) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_MAX_BILLABLE_DAYS, maxBillableDays);
        }
        if (billableDays < minimumRentalDays) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_BELOW_MINIMUM_DAYS, minimumRentalDays);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public long calculateBillableDays(final OffsetDateTime startDate, final OffsetDateTime endDate) {
        return BillableDays.between(startDate, endDate);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ReservationPlan> planReservationByCar(
            final long carId, final LocalDate firstBillableDay, final LocalDate lastBillableDay) {
        // One overlapping-range query; effective row per day is the first cover in
        // (createdAt DESC, id DESC) order — same precedence as findEffectiveForDayByCar.
        final List<CarAvailability> overlapping =
                carAvailabilityService.findOverlappingRangeByCar(carId, firstBillableDay, lastBillableDay);
        BigDecimal total = BigDecimal.ZERO;
        final LinkedHashSet<Long> coveringIds = new LinkedHashSet<>();
        CarAvailability firstDayAvailability = null;
        for (LocalDate day = firstBillableDay; !day.isAfter(lastBillableDay); day = day.plusDays(1)) {
            final Optional<CarAvailability> effective = resolveEffectiveForDay(overlapping, day);
            if (effective.isEmpty() || effective.get().getKind() == CarAvailability.Kind.WITHDRAWN) {
                return Optional.empty();
            }
            final CarAvailability av = effective.get();
            if (firstDayAvailability == null) {
                firstDayAvailability = av;
            }
            coveringIds.add(av.getId());
            total = total.add(av.getDayPriceValue());
        }
        if (firstDayAvailability == null) {
            return Optional.empty();
        }
        return Optional.of(new ReservationPlan(total, coveringIds, firstDayAvailability));
    }

    // ---------------------------------------------------------------------------------------
    // Rider input validations
    // ---------------------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public void validateWallPickupDateNotBeforeToday(final OffsetDateTime startDate) {
        final LocalDate pickupDay = startDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        final LocalDate today = LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE));
        if (pickupDay.isBefore(today)) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_DATES_NOT_FROM_TODAY);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void validatePickupAtLeastConfiguredLeadAhead(final OffsetDateTime startDate) {
        final Instant now = clock.instant();
        final int pickupLeadHours = reservationTimingPolicy.getPickupLeadHours();
        if (!startDate.toInstant().isAfter(now.plus(pickupLeadHours, ChronoUnit.HOURS))) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_PICKUP_MIN_24H, pickupLeadHours);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public OffsetDateTime pickupAt(final long carId, final LocalDate day) {
        return atWallTime(day, requireOffered(carId, day).getCheckInTime());
    }

    @Override
    @Transactional(readOnly = true)
    public OffsetDateTime returnAt(final long carId, final LocalDate day) {
        return atWallTime(day, requireOffered(carId, day).getCheckOutTime());
    }

    private static OffsetDateTime atWallTime(final LocalDate day, final LocalTime time) {
        return day.atTime(time).atZone(AppTimezone.WALL_ZONE).toInstant().atOffset(ZoneOffset.UTC);
    }

    /** The availability in force on {@code day}, which has to offer it. */
    private CarAvailability requireOffered(final long carId, final LocalDate day) {
        return carAvailabilityService
                .findEffectiveForDayByCar(carId, day)
                .filter(a -> a.getKind() == CarAvailability.Kind.OFFERED)
                .orElseThrow(() -> new RiderReservationException(
                        MessageKeys.RESERVATION_RIDER_OUTSIDE_AVAILABILITY));
    }

    @Override
    @Transactional(readOnly = true)
    public void validateHandoverTimesMatchEffectiveAvailability(
            final long carId, final OffsetDateTime startDate, final OffsetDateTime endDate) {
        final LocalDate pickupDay = startDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        final LocalDate returnDay = endDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        final LocalTime submittedCheckIn = startDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalTime();
        final LocalTime submittedCheckOut = endDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalTime();

        final CarAvailability pickupAv = requireOffered(carId, pickupDay);
        if (!submittedCheckIn.equals(pickupAv.getCheckInTime())) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_HANDOVER_TIME_MISMATCH);
        }

        final CarAvailability returnAv = pickupDay.equals(returnDay) ? pickupAv : requireOffered(carId, returnDay);
        if (!submittedCheckOut.equals(returnAv.getCheckOutTime())) {
            throw new RiderReservationException(MessageKeys.RESERVATION_RIDER_HANDOVER_TIME_MISMATCH);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean reservationIntervalFitsCarAvailability(
            final long carId,
            final Long availabilityId,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate) {
        final LocalDate firstDay = startDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        final LocalDate lastDay = endDate.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDate();
        if (availabilityId != null) {
            final Optional<CarAvailability> specific = carAvailabilityService.findById(availabilityId);
            if (specific.isEmpty() || specific.get().getCarId() != carId
                    || specific.get().getKind() != CarAvailability.Kind.OFFERED) {
                return false;
            }
            final CarAvailability av = specific.get();
            if (firstDay.isBefore(av.getStartInclusive()) || lastDay.isAfter(av.getEndInclusive())) {
                return false;
            }
        }
        final List<CarAvailability> overlapping =
                carAvailabilityService.findOverlappingRangeByCar(carId, firstDay, lastDay);
        for (LocalDate day = firstDay; !day.isAfter(lastDay); day = day.plusDays(1)) {
            final Optional<CarAvailability> eff = resolveEffectiveForDay(overlapping, day);
            if (eff.isEmpty() || eff.get().getKind() == CarAvailability.Kind.WITHDRAWN) {
                return false;
            }
        }
        return true;
    }

    /**
     * First overlapping row that covers {@code day}. {@code overlapping} must already be ordered by
     * {@code createdAt DESC, id DESC} (see {@code CarAvailabilityDao#findOverlappingRangeByCar}).
     */
    private static Optional<CarAvailability> resolveEffectiveForDay(
            final List<CarAvailability> overlapping, final LocalDate day) {
        return overlapping.stream()
                .filter(a -> !a.getStartInclusive().isAfter(day) && !a.getEndInclusive().isBefore(day))
                .findFirst();
    }
}
