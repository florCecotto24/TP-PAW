package ar.edu.itba.paw.services.car;


import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.AvailabilityRiderLeadViolationException;
import ar.edu.itba.paw.exception.car.CarAvailabilityNotFoundException;
import ar.edu.itba.paw.exception.car.CarAvailabilityNothingToWithdrawException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.AvailabilityCreateInput;
import ar.edu.itba.paw.models.dto.car.AvailabilityPatchCommand;
import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.models.util.time.RiderPickupLeadTime;
import ar.edu.itba.paw.persistence.car.CarAvailabilityDao;
import ar.edu.itba.paw.policy.CarAvailabilityCheckInOutPolicy;
import ar.edu.itba.paw.policy.CarAvailabilityPolicy;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.util.CarAvailabilityCalendarMath;
import ar.edu.itba.paw.util.CarAvailabilityCalendarMath.DateRange;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.UserReadinessService;
import ar.edu.itba.paw.services.user.UserService;
/**
 * Owns car_availability persistence + owner-driven mutations (create/edit/withdraw/listing) +
 * publish-flow validations (rider lead, wall calendar, minimum rental days).
 *
 * The bookable-day calendar derivations + per-car pricing aggregates live in
 * {@link CarAvailabilityCalendarServiceImpl}; this service's interface also exposes them and delegates there.
 */
@Service
public class CarAvailabilityServiceImpl implements CarAvailabilityService {

    private static final Set<Car.Status> STATUSES_THAT_OFFER_DAYS = Collections.unmodifiableSet(
            EnumSet.of(Car.Status.ACTIVE, Car.Status.PAUSED, Car.Status.UNAVAILABLE));

    private final CarAvailabilityDao carAvailabilityDao;
    private final ReservationService reservationService;
    private final CarService carService;
    private final UserService userService;
    private final UserReadinessService userReadinessService;
    private final ReservationTimingPolicy reservationTimingPolicy;
    private final CarAvailabilityPolicy carAvailabilityPolicy;
    private final CarAvailabilityCalendarService carAvailabilityCalendarService;
    private final ReservationAvailabilityService reservationAvailabilityService;
    private final CarAvailabilityCheckInOutPolicy carAvailabilityCheckInOutPolicy;
    private final Clock clock;

    @Autowired
    public CarAvailabilityServiceImpl(
            final CarAvailabilityDao carAvailabilityDao,
            @Lazy final ReservationService reservationService,
            @Lazy final CarService carService,
            final UserService userService,
            final UserReadinessService userReadinessService,
            final ReservationTimingPolicy reservationTimingPolicy,
            final CarAvailabilityPolicy carAvailabilityPolicy,
            @Lazy final CarAvailabilityCalendarService carAvailabilityCalendarService,
            final ReservationAvailabilityService reservationAvailabilityService,
            final CarAvailabilityCheckInOutPolicy carAvailabilityCheckInOutPolicy,
            final Clock clock) {
        this.carAvailabilityDao = carAvailabilityDao;
        this.reservationService = reservationService;
        this.carService = carService;
        this.userService = userService;
        this.userReadinessService = userReadinessService;
        this.reservationTimingPolicy = reservationTimingPolicy;
        this.carAvailabilityPolicy = carAvailabilityPolicy;
        this.carAvailabilityCalendarService = carAvailabilityCalendarService;
        this.reservationAvailabilityService = reservationAvailabilityService;
        this.carAvailabilityCheckInOutPolicy = carAvailabilityCheckInOutPolicy;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarAvailability> findById(final long availabilityId) {
        return carAvailabilityDao.findById(availabilityId);
    }

    @Override
    @Transactional(readOnly = true)
    public CarAvailability getCurrentForCar(final long carId, final long availabilityId) {
        return carAvailabilityDao.findCurrentById(carId, availabilityId)
                .orElseThrow(() -> new CarAvailabilityNotFoundException(availabilityId));
    }

    @Override
    @Transactional(readOnly = true)
    public CarAvailability getStoredForCar(final long carId, final long availabilityId) {
        return carAvailabilityDao.findCurrentById(carId, availabilityId)
                .or(() -> carAvailabilityDao.findById(availabilityId)
                        .filter(row -> row.getCarId() == carId)
                        .filter(row -> row.getKind() == CarAvailability.Kind.WITHDRAWN
                                || reservationAvailabilityService.isReferencedByReservation(availabilityId)))
                .orElseThrow(() -> new CarAvailabilityNotFoundException(availabilityId));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarAvailability> findEffectiveForDayByCar(final long carId, final LocalDate day) {
        return carAvailabilityDao.findEffectiveForDayByCar(carId, day);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarAvailability> findOverlappingRangeByCar(final long carId, final LocalDate from, final LocalDate to) {
        return carAvailabilityDao.findOverlappingRangeByCar(carId, from, to);
    }

    private List<CarAvailability> createCarAvailabilityPeriods(
            final long carId,
            final BigDecimal dayPrice,
            final String street,
            final String number,
            final Long neighborhoodId,
            final LocalTime checkInTime,
            final LocalTime checkOutTime,
            final List<AvailabilityPeriod> periods,
            final List<BigDecimal> periodPrices,
            final int minimumRentalDays) {
        CarAvailabilityCalendarMath.validateMinimumRentalDaysAgainstPeriods(minimumRentalDays, periods);
        final List<CarAvailability> result = new ArrayList<>();
        for (int i = 0; i < periods.size(); i++) {
            final AvailabilityPeriod period = periods.get(i);
            final BigDecimal periodPrice = (periodPrices != null && i < periodPrices.size() && periodPrices.get(i) != null)
                    ? periodPrices.get(i)
                    : dayPrice;
            final CarAvailability row = carAvailabilityDao.createFullForCar(
                    carId,
                    period.getStartInclusive(),
                    period.getEndInclusive(),
                    periodPrice,
                    street,
                    number,
                    neighborhoodId,
                    checkInTime,
                    checkOutTime,
                    CarAvailability.Kind.OFFERED);
            result.add(row);
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarAvailability> findByCarId(final long carId) {
        return carAvailabilityDao.findByCarId(carId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarAvailability> findCurrentByCar(
            final long carId, final LocalDate from, final LocalDate until, final int page, final int pageSize) {
        CarAvailabilityCalendarMath.requireOrderedRange(from, until);
        return carAvailabilityDao.findCurrentByCar(carId, from, until, page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarAvailability> findByCarIdsEndingOnOrAfter(
            final Collection<Long> carIds,
            final LocalDate minEndDate) {
        return carAvailabilityDao.findByCarIdsEndingOnOrAfter(carIds, minEndDate);
    }

    @Override
    @Transactional(readOnly = true)
    public void requireMinimumFitsPeriods(final long carId, final int minimumRentalDays) {
        final LocalDate today = LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE));
        final List<CarAvailability> rows = carAvailabilityDao.findByCarIdsEndingOnOrAfter(List.of(carId), today);
        final List<AvailabilityPeriod> periods = rows.stream()
                .filter(row -> row.getKind() == CarAvailability.Kind.OFFERED)
                .filter(row -> decidesSomeDayFrom(today, row, rows))
                .map(row -> AvailabilityPeriod.of(row.getStartInclusive(), row.getEndInclusive()))
                .toList();
        CarAvailabilityCalendarMath.validateMinimumRentalDaysAgainstPeriods(minimumRentalDays, periods);
    }

    @Override
    @Transactional
    public void applyOwnerWithdrawByCar(final long carId, final long availabilityId) {
        requireCar(carId);
        // Serialize against concurrent booking and edits before reading the car's rows.
        carService.lockForReservationWrite(carId);
        requireCarNotDeactivated(carId);
        final CarAvailability target = reloadCurrentForCar(carId, availabilityId);
        final List<CarAvailability> rows = new ArrayList<>(carAvailabilityDao.findByCarId(carId));
        final SortedSet<LocalDate> days = daysDecidedBy(target, rows);
        rejectIfReservationsOverlapAnyChunkByCar(carId, CarAvailabilityCalendarMath.contiguousRanges(days),
                MessageKeys.CAR_AVAILABILITY_WITHDRAW_CONFLICT);
        if (!reservationAvailabilityService.isReferencedByReservation(availabilityId)) {
            carAvailabilityDao.delete(availabilityId);
            rows.removeIf(row -> row.getId() == availabilityId);
        }
        withdrawOfferedDays(carId, days, rows, target);
    }

    @Override
    @Transactional
    public CarAvailability applyOwnerWithdrawRangeByCar(
            final long carId,
            final LocalDate startInclusive,
            final LocalDate endInclusive) {
        Objects.requireNonNull(startInclusive, "startInclusive");
        Objects.requireNonNull(endInclusive, "endInclusive");
        requireCar(carId);
        if (endInclusive.isBefore(startInclusive)) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER);
        }
        carAvailabilityPolicy.validateEndWithinHorizon(
                LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE)), endInclusive);
        requireOwnerOfCarNotBlocked(carId);

        // Serialize against concurrent booking before the overlap check + WITHDRAWN write.
        carService.lockForReservationWrite(carId);
        requireCarNotDeactivated(carId);
        final List<DateRange> withdrawnChunks = List.of(new DateRange(startInclusive, endInclusive));
        rejectIfReservationsOverlapAnyChunkByCar(carId, withdrawnChunks,
                MessageKeys.CAR_AVAILABILITY_WITHDRAW_CONFLICT);

        // The WITHDRAWN row copies the terms of the first offered day in the range: its columns are not nullable.
        final CarAvailability template = firstOfferedRowInRange(
                carAvailabilityDao.findByCarId(carId), startInclusive, endInclusive)
                .orElseThrow(CarAvailabilityNothingToWithdrawException::new);
        return insertRow(carId, withdrawnChunks.get(0), template, CarAvailability.Kind.WITHDRAWN);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Boolean> hasRiderBookableSegmentsByCarIds(
            final Collection<Long> carIds, final Instant now) {
        return carAvailabilityCalendarService.hasRiderBookableSegmentsByCarIds(carIds, now);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookableSegmentProjection> getBookableSegmentsForRiderDatePickerByCar(
            final long carId, final LocalDate from, final LocalDate until) {
        CarAvailabilityCalendarMath.requireOrderedRange(from, until);
        if (requireCar(carId).getStatus() != Car.Status.ACTIVE) {
            return List.of();
        }
        return carAvailabilityCalendarService.getBookableSegmentsForRiderDatePickerByCar(
                carId, from, until, Instant.now(clock));
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookableSegmentProjection> getOfferedSegmentsByCar(
            final long carId, final LocalDate from, final LocalDate until) {
        return carAvailabilityCalendarService.getOfferedSegmentsByCar(carId, from, until);
    }

    private void rejectIfReservationsOverlapAnyChunkByCar(
            final long carId, final List<DateRange> chunks, final String conflictMessageKey) {
        if (chunks.isEmpty()) {
            return;
        }
        final ZoneId wall = AppTimezone.WALL_ZONE;
        // Compute the [min start, max end] envelope so the helper does not rely on the caller
        // passing chunks pre-sorted by start.
        LocalDate envStart = chunks.get(0).start();
        LocalDate envEnd = chunks.get(0).end();
        for (final DateRange chunk : chunks) {
            if (chunk.start().isBefore(envStart)) {
                envStart = chunk.start();
            }
            if (chunk.end().isAfter(envEnd)) {
                envEnd = chunk.end();
            }
        }
        final OffsetDateTime fromUtc = envStart.atStartOfDay(wall).toOffsetDateTime();
        final OffsetDateTime toUtc = envEnd.plusDays(1).atStartOfDay(wall).toOffsetDateTime();
        final List<BlockingReservationProjection> blocking =
                reservationService.findBlockingReservationsByCarIdInRange(carId, fromUtc, toUtc);
        for (final BlockingReservationProjection r : blocking) {
            final LocalDate rStart = r.getStartDate().atZoneSameInstant(wall).toLocalDate();
            final LocalDate rEnd = r.getEndDate().atZoneSameInstant(wall).toLocalDate();
            for (final DateRange chunk : chunks) {
                if (!rEnd.isBefore(chunk.start()) && !rStart.isAfter(chunk.end())) {
                    throw new ReservationConflictException(conflictMessageKey);
                }
            }
        }
    }

    private static List<DateRange> periodsToDateRanges(final List<AvailabilityPeriod> periods) {
        if (periods == null || periods.isEmpty()) {
            return List.of();
        }
        final List<DateRange> out = new ArrayList<>(periods.size());
        for (final AvailabilityPeriod p : periods) {
            out.add(new DateRange(p.getStartInclusive(), p.getEndInclusive()));
        }
        return out;
    }

    private void validatePublicationAvailabilityRiderLead(
            final List<AvailabilityPeriod> periods, final LocalTime checkInTime, final Instant now) {
        if (periods == null || periods.isEmpty()) {
            return;
        }
        final int pickupLeadHours = reservationTimingPolicy.getPickupLeadHours();
        final LocalTime pickup = checkInTime != null ? checkInTime : CarAvailability.DEFAULT_CHECK_IN_TIME;
        final LocalDate minStart = RiderPickupLeadTime.minCarAvailabilityFirstDayInclusive(
                pickup, AppTimezone.WALL_ZONE, now, pickupLeadHours);
        for (final AvailabilityPeriod period : periods) {
            if (period.getStartInclusive().isBefore(minStart)) {
                throw new AvailabilityRiderLeadViolationException(
                        MessageKeys.CAR_AVAILABILITY_ROW_RIDER_LEAD_TIME, minStart, pickupLeadHours);
            }
        }
    }

    private void validateEditAvailabilityRiderLead(
            final List<AvailabilityPeriod> periods,
            final LocalTime checkInTime,
            final Instant now,
            final LocalDate originalStartInclusive) {
        if (periods == null || periods.isEmpty()) {
            return;
        }
        // If the start date is unchanged the lead-time requirement was already satisfied
        // when the period was originally published (it may even be in progress), so
        // re-validating it would incorrectly block price / end-date edits.
        final LocalDate newStart = periods.get(0).getStartInclusive();
        if (newStart.equals(originalStartInclusive)) {
            return;
        }
        validatePublicationAvailabilityRiderLead(periods, checkInTime, now);
    }

    private void validatePublicationAvailabilityAgainstWallCalendar(final List<AvailabilityPeriod> periods) {
        carAvailabilityPolicy.validateAvailabilityWithinPublishHorizon(
                LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE)), periods);
    }

    @Override
    @Transactional
    public List<CarAvailability> createListing(
            final long ownerUserId, final long carId, final AvailabilityCreateInput input) {
        Objects.requireNonNull(input, "input");
        final Instant now = Instant.now(clock);
        // Opening a new availability window makes the car bookable again. The UI hides the entry point for
        // blocked owners, but a direct POST must still be rejected.
        requireOwnerOfCarNotBlocked(carId);
        final User owner = userService.getUserById(ownerUserId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        if (!userReadinessService.hasValidCbu(owner)) {
            throw new CarValidationException(MessageKeys.CAR_PUBLISH_CBU_REQUIRED);
        }
        validatePublicationAvailabilityRiderLead(input.periods(), input.checkInTime(), now);
        validatePublicationAvailabilityAgainstWallCalendar(input.periods());
        // Days that already hold active reservations cannot be re-published: the new OFFERED row
        // would be invisible to those reservations (bridge-anchored) and to any new booking
        // (hasActiveOverlapByCar blocks them), so the publication is product-meaningless. Rejecting
        // here keeps the picker's disabled-days contract honest server-side.
        // Serialize against concurrent booking before the overlap check + OFFERED writes.
        carService.lockForStatusWrite(carId);
        final Car car = requireCar(carId);
        if (!car.isOwnedBy(ownerUserId)) {
            throw new CarNotFoundException(carId);
        }
        requireCarThatOffersDays(car);
        rejectIfReservationsOverlapAnyChunkByCar(
                carId,
                periodsToDateRanges(input.periods()),
                MessageKeys.CAR_AVAILABILITY_PUBLISH_CONFLICT);
        final List<CarAvailability> created = createCarAvailabilityPeriods(
                carId,
                input.pricePerDay(),
                input.startPointStreet(),
                input.rawStartPointNumber(),
                input.rawNeighborhoodId(),
                input.checkInTime(),
                input.checkOutTime(),
                input.periods(),
                input.periodPrices(),
                car.getMinimumRentalDays());
        carService.republishIfBookable(carId, now);
        return created;
    }

    @Override
    @Transactional
    public CarAvailability editAvailability(
            final long carId,
            final long availabilityId,
            final AvailabilityPatchCommand patch) {
        Objects.requireNonNull(patch, "patch");
        final Instant now = Instant.now(clock);
        // Defense-in-depth: an edit can extend a window or move it forward, which both re-introduce
        // bookable days.
        requireOwnerOfCarNotBlocked(carId);
        // Serialize against concurrent booking and edits before reading the car's rows.
        carService.lockForStatusWrite(carId);
        requireCarNotDeactivated(carId);
        final CarAvailability old = reloadCurrentForCar(carId, availabilityId);
        final AvailabilityCreateInput input = termsAfter(old, patch);
        final AvailabilityPeriod newPeriod = input.periods().get(0);
        CarAvailabilityCalendarMath.requireOrderedRange(
                newPeriod.getStartInclusive(), newPeriod.getEndInclusive());
        validatePublicationAvailabilityAgainstWallCalendar(input.periods());
        validateEditedLength(old, newPeriod);
        carAvailabilityCheckInOutPolicy.validateTimes(input.checkInTime(), input.checkOutTime());
        if (input.rawNeighborhoodId() == null) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_PICKUP_LOCATION_REQUIRED);
        }
        validateEditAvailabilityRiderLead(
                input.periods(), input.checkInTime(), now, old.getStartInclusive());

        final List<CarAvailability> rows = new ArrayList<>(carAvailabilityDao.findByCarId(carId));
        final SortedSet<LocalDate> newDays = CarAvailabilityCalendarMath.daysBetween(
                newPeriod.getStartInclusive(), newPeriod.getEndInclusive());
        final SortedSet<LocalDate> droppedDays = CarAvailabilityCalendarMath.daysBetween(
                old.getStartInclusive(), old.getEndInclusive());
        droppedDays.removeAll(newDays);
        removeDaysDecidedByNewerRows(droppedDays, old, rows);
        removeDaysDecidedByNewerRows(newDays, old, rows);
        if (newDays.isEmpty()) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_EDIT_HIDDEN);
        }
        // Only the days the period gains are published now: the rest of an edit stays open on any car that is not
        // deactivated.
        final SortedSet<LocalDate> addedDays = new TreeSet<>(newDays);
        addedDays.removeAll(CarAvailabilityCalendarMath.daysBetween(old.getStartInclusive(), old.getEndInclusive()));
        if (!addedDays.isEmpty()) {
            requireCarThatOffersDays(requireCar(carId));
        }
        rejectIfReservationsOverlapAnyChunkByCar(carId, CarAvailabilityCalendarMath.contiguousRanges(droppedDays),
                MessageKeys.CAR_AVAILABILITY_EDIT_CONFLICT);
        rejectIfReservationsOverlapAnyChunkByCar(carId, CarAvailabilityCalendarMath.contiguousRanges(addedDays),
                MessageKeys.CAR_AVAILABILITY_PUBLISH_CONFLICT);

        // A period a reservation was priced with is that reservation's pickup snapshot (address, times):
        // it never changes in place. New terms go in a new row on top of it.
        if (reservationAvailabilityService.isReferencedByReservation(availabilityId)) {
            final List<CarAvailability> offered = new ArrayList<>();
            for (final DateRange chunk : CarAvailabilityCalendarMath.contiguousRanges(newDays)) {
                offered.add(carAvailabilityDao.createFullForCar(
                        carId, chunk.start(), chunk.end(), input.pricePerDay(),
                        input.startPointStreet(), input.rawStartPointNumber(), input.rawNeighborhoodId(),
                        input.checkInTime(), input.checkOutTime(), CarAvailability.Kind.OFFERED));
            }
            withdrawOfferedDays(carId, droppedDays, rows, old);
            carService.republishIfBookable(carId, now);
            return offered.get(0);
        }
        rows.removeIf(row -> row.getId() == availabilityId);
        withdrawOfferedDays(carId, droppedDays, rows, old);
        final CarAvailability updated = carAvailabilityDao.update(
                        availabilityId, newPeriod.getStartInclusive(), newPeriod.getEndInclusive(),
                        input.pricePerDay(), input.startPointStreet(), input.rawStartPointNumber(),
                        input.rawNeighborhoodId(), input.checkInTime(), input.checkOutTime())
                .orElseThrow(() -> new CarAvailabilityNotFoundException(availabilityId));
        carService.republishIfBookable(carId, now);
        return updated;
    }

    /**
     * New dates have to leave room for the minimum of the car, as when publishing. A period stored shorter than that
     * minimum keeps its dates, so its price can still change.
     */
    private static void validateEditedLength(final CarAvailability current, final AvailabilityPeriod edited) {
        if (edited.getStartInclusive().equals(current.getStartInclusive())
                && edited.getEndInclusive().equals(current.getEndInclusive())) {
            return;
        }
        CarAvailabilityCalendarMath.validateMinimumRentalDaysAgainstPeriods(
                current.getCar().getMinimumRentalDays(), List.of(edited));
    }

    /** The terms of {@code current} with the ones {@code patch} changes. */
    private static AvailabilityCreateInput termsAfter(
            final CarAvailability current, final AvailabilityPatchCommand patch) {
        final BigDecimal dayPrice = changedOr(patch.getDayPrice(), current.getDayPriceValue());
        return new AvailabilityCreateInput(
                dayPrice,
                changedOr(patch.getStartPointStreet(), current.getStartPointStreet()),
                changedOr(patch.getStartPointNumber(), current.getStartPointNumber().orElse(null)),
                changedOr(patch.getNeighborhoodId(), current.getNeighborhoodId().orElse(null)),
                changedOr(patch.getCheckInTime(), current.getCheckInTime()),
                changedOr(patch.getCheckOutTime(), current.getCheckOutTime()),
                List.of(AvailabilityPeriod.of(
                        changedOr(patch.getStartDate(), current.getStartInclusive()),
                        changedOr(patch.getEndDate(), current.getEndInclusive()))),
                List.of(dayPrice));
    }

    private static <T> T changedOr(final T changed, final T current) {
        return changed != null ? changed : current;
    }

    /** The current period once the car is locked, with the values other writes left in it. */
    private CarAvailability reloadCurrentForCar(final long carId, final long availabilityId) {
        return carAvailabilityDao.reloadCurrentById(carId, availabilityId)
                .orElseThrow(() -> new CarAvailabilityNotFoundException(availabilityId));
    }

    /** Covers with WITHDRAWN rows, with the terms of {@code terms}, the {@code days} that {@code rows} offer. */
    private void withdrawOfferedDays(
            final long carId,
            final SortedSet<LocalDate> days,
            final List<CarAvailability> rows,
            final CarAvailability terms) {
        for (final DateRange chunk : offeredRanges(days, rows)) {
            insertRow(carId, chunk, terms, CarAvailability.Kind.WITHDRAWN);
        }
    }

    /** The stretches of {@code days} that {@code rows} offer. */
    static List<DateRange> offeredRanges(final SortedSet<LocalDate> days, final List<CarAvailability> rows) {
        final SortedSet<LocalDate> offered = new TreeSet<>(days);
        offered.removeIf(day -> decidingRow(rows, day)
                .filter(row -> row.getKind() == CarAvailability.Kind.OFFERED)
                .isEmpty());
        return CarAvailabilityCalendarMath.contiguousRanges(offered);
    }

    /** The days of {@code row} that no newer row of {@code carRows} decides. */
    static SortedSet<LocalDate> daysDecidedBy(final CarAvailability row, final List<CarAvailability> carRows) {
        final SortedSet<LocalDate> days = CarAvailabilityCalendarMath.daysBetween(
                row.getStartInclusive(), row.getEndInclusive());
        removeDaysDecidedByNewerRows(days, row, carRows);
        return days;
    }

    /** The newest of {@code rows} that covers {@code day}. */
    private static Optional<CarAvailability> decidingRow(final List<CarAvailability> rows, final LocalDate day) {
        return rows.stream()
                .filter(row -> covers(row, day))
                .min(CarAvailability.NEWEST_FIRST);
    }

    /** Takes out of {@code days} those that a row created after {@code row} (offered or withdrawn) already decides. */
    private static void removeDaysDecidedByNewerRows(
            final SortedSet<LocalDate> days, final CarAvailability row, final List<CarAvailability> carRows) {
        for (final CarAvailability other : carRows) {
            if (other.getId() != row.getId() && CarAvailability.NEWEST_FIRST.compare(other, row) < 0) {
                days.removeIf(day -> covers(other, day));
            }
        }
    }

    private static boolean decidesSomeDayFrom(
            final LocalDate firstDay, final CarAvailability row, final List<CarAvailability> carRows) {
        final LocalDate start = row.getStartInclusive().isBefore(firstDay) ? firstDay : row.getStartInclusive();
        final SortedSet<LocalDate> days = CarAvailabilityCalendarMath.daysBetween(start, row.getEndInclusive());
        removeDaysDecidedByNewerRows(days, row, carRows);
        return !days.isEmpty();
    }

    private static boolean covers(final CarAvailability row, final LocalDate day) {
        return !day.isBefore(row.getStartInclusive()) && !day.isAfter(row.getEndInclusive());
    }

    /** The row that offers the first offered day of the range, if any day of it is offered. */
    private static Optional<CarAvailability> firstOfferedRowInRange(
            final List<CarAvailability> carRows, final LocalDate startInclusive, final LocalDate endInclusive) {
        final LocalDate firstCoveredDay = carRows.stream()
                .map(CarAvailability::getStartInclusive)
                .min(Comparator.naturalOrder())
                .filter(startInclusive::isBefore)
                .orElse(startInclusive);
        for (LocalDate day = firstCoveredDay; !day.isAfter(endInclusive); day = day.plusDays(1)) {
            final Optional<CarAvailability> deciding = decidingRow(carRows, day);
            if (deciding.isPresent() && deciding.get().getKind() == CarAvailability.Kind.OFFERED) {
                return deciding;
            }
        }
        return Optional.empty();
    }

    /** Inserts a row for {@code chunk} with the terms of {@code terms} (price, pickup point, times). */
    private CarAvailability insertRow(
            final long carId, final DateRange chunk, final CarAvailability terms, final CarAvailability.Kind kind) {
        return carAvailabilityDao.createFullForCar(
                carId, chunk.start(), chunk.end(),
                terms.getDayPriceValue(),
                terms.getStartPointStreet(),
                terms.getStartPointNumber().orElse(null),
                terms.getNeighborhoodId().orElse(null),
                terms.getCheckInTime(),
                terms.getCheckOutTime(),
                kind);
    }

    /**
     * Throws {@link CarValidationException} with {@link MessageKeys#CAR_MUTATION_OWNER_BLOCKED} when the
     * owner of {@code carId} is currently blocked. Used to create or edit availability, which could re-introduce
     * a bookable car, and to withdraw a range of dates. Reads the car through {@link CarService} and the owner through
     * {@link UserService} to respect the "service may only call its own DAO" rule.
     *
     * @throws CarNotFoundException when there is no such car
     */
    private void requireOwnerOfCarNotBlocked(final long carId) {
        final long ownerId = requireCar(carId).getOwnerId();
        if (userService.getUserById(ownerId).map(u -> u.isBlocked()).orElse(false)) {
            throw new CarValidationException(MessageKeys.CAR_MUTATION_OWNER_BLOCKED);
        }
    }

    /** Deactivating a car is final, so its periods no longer change. Called with the car locked. */
    private void requireCarNotDeactivated(final long carId) {
        if (requireCar(carId).getStatus() == Car.Status.DEACTIVATED) {
            throw new CarStatusTransitionConflictException(carId);
        }
    }

    /**
     * Days are only offered on a car with an approved model that can return to the market (ACTIVE, PAUSED or
     * UNAVAILABLE); DEACTIVATED, LACK_DOC and ADMIN_PAUSED cars must be restored first. Booking them still requires
     * ACTIVE.
     */
    private static void requireCarThatOffersDays(final Car car) {
        if (car.getCarModel().isEmpty()) {
            throw new CarValidationException(MessageKeys.CAR_ACTIVATE_MODEL_REQUIRED);
        }
        if (car.isModelPendingValidation()) {
            throw new CarValidationException(MessageKeys.CAR_CREATE_MODEL_PENDING);
        }
        if (!STATUSES_THAT_OFFER_DAYS.contains(car.getStatus())) {
            throw new CarValidationException(MessageKeys.CAR_INVALID_STATUS_TRANSITION);
        }
    }

    private Car requireCar(final long carId) {
        return carService.getCarById(carId).orElseThrow(() -> new CarNotFoundException(carId));
    }
}
