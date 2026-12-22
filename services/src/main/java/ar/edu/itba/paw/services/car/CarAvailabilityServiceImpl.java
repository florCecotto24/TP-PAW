package ar.edu.itba.paw.services.car;


import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.AvailabilityRiderLeadViolationException;
import ar.edu.itba.paw.exception.car.CarAvailabilityNothingToWithdrawException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.AvailabilityCreateInput;
import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.models.util.time.RiderPickupLeadTime;
import ar.edu.itba.paw.persistence.car.CarAvailabilityDao;
import ar.edu.itba.paw.policy.CarAvailabilityPolicy;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.util.CarAvailabilityCalendarMath;
import ar.edu.itba.paw.util.CarAvailabilityCalendarMath.DateRange;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
 * <p>The bookable-day calendar derivations + per-car pricing aggregates live in
 * {@link CarAvailabilityCalendarServiceImpl}; the corresponding methods are kept on this
 * service's interface (back-compat) and delegated through.</p>
 */
@Service
public class CarAvailabilityServiceImpl implements CarAvailabilityService {

    private final CarAvailabilityDao carAvailabilityDao;
    private final ReservationService reservationService;
    private final CarService carService;
    private final UserService userService;
    private final UserReadinessService userReadinessService;
    private final ReservationTimingPolicy reservationTimingPolicy;
    private final CarAvailabilityPolicy carAvailabilityPolicy;
    private final CarAvailabilityCalendarService carAvailabilityCalendarService;
    private final ReservationAvailabilityService reservationAvailabilityService;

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
            final ReservationAvailabilityService reservationAvailabilityService) {
        this.carAvailabilityDao = carAvailabilityDao;
        this.reservationService = reservationService;
        this.carService = carService;
        this.userService = userService;
        this.userReadinessService = userReadinessService;
        this.reservationTimingPolicy = reservationTimingPolicy;
        this.carAvailabilityPolicy = carAvailabilityPolicy;
        this.carAvailabilityCalendarService = carAvailabilityCalendarService;
        this.reservationAvailabilityService = reservationAvailabilityService;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarAvailability> findById(final long availabilityId) {
        return carAvailabilityDao.findById(availabilityId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarAvailability> findByIdForCar(final long carId, final long availabilityId) {
        return carAvailabilityDao.findById(availabilityId)
                .filter(av -> av.getCarId() == carId);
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
        // Defense-in-depth: opening a new availability window makes the car bookable again. The UI hides
        // the entry point for blocked owners, but a direct POST must still be rejected.
        requireOwnerOfCarNotBlocked(carId);
        if (carService.isModelPendingValidation(carId)) {
            throw new CarValidationException(MessageKeys.CAR_CREATE_MODEL_PENDING);
        }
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
        carService.updateMinimumRentalDays(carId, minimumRentalDays);
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarAvailability> findByCarId(final long carId) {
        return carAvailabilityDao.findByCarId(carId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarAvailability> findEffectiveOfferedByCarPaginated(
            final long carId, final int page, final int pageSize) {
        return slicePage(effectiveOfferedAvailabilityFor(carId), page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<BookableSegmentProjection> getEffectiveSegmentsForOwnerCalendarInRangePaginated(
            final long carId,
            final LocalDate from,
            final LocalDate to,
            final int page,
            final int pageSize) {
        final List<BookableSegmentProjection> segments =
                carAvailabilityCalendarService.getEffectiveSegmentsForOwnerCalendarInRange(carId, from, to);
        return slicePage(segments, page, pageSize);
    }

    /**
     * In-memory page slice for effective/calendar projections.
     * Month-scoped lists are already bounded (typically tens of rows after merge).
     * Pushing {@code computeEffectiveOffered} into SQL is intentionally deferred:
     * effective rows are a JVM merge of overlapping OFFERED/WITHDRAWN intervals,
     * not a simple OFFSET query.
     */
    private static <T> Page<T> slicePage(final List<T> all, final int page, final int pageSize) {
        final int safePage = Math.max(0, page);
        final int safePageSize = Math.max(1, pageSize);
        final int total = all.size();
        final int fromIndex = Math.min(safePage * safePageSize, total);
        final int toIndex = Math.min(fromIndex + safePageSize, total);
        final List<T> content = fromIndex < toIndex ? all.subList(fromIndex, toIndex) : List.of();
        return new Page<>(content, safePage, safePageSize, total);
    }

    /**
     * Private helper that resolves the currently-effective OFFERED rows for the car via the
     * calendar service. Kept separate from the paginated public method so the resolution logic
     * has a single call site.
     */
    private List<CarAvailability> effectiveOfferedAvailabilityFor(final long carId) {
        return carAvailabilityCalendarService.findEffectiveOfferedByCar(carId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarAvailability> findByCarIdsEndingOnOrAfter(
            final Collection<Long> carIds,
            final LocalDate minEndDate) {
        return carAvailabilityDao.findByCarIdsEndingOnOrAfter(carIds, minEndDate);
    }

    @Override
    @Transactional
    public void applyOwnerWithdrawByCar(final long carId, final long availabilityId) {
        final CarAvailability target = requireOfferedRowOfCar(carId, availabilityId);
        // Serialize against concurrent booking and edits before reading the car's rows.
        carService.lockForReservationWrite(carId);
        // Only the days this period still decides: a newer period on some of its days stays as it is.
        final SortedSet<LocalDate> days = CarAvailabilityCalendarMath.daysBetween(
                target.getStartInclusive(), target.getEndInclusive());
        days.removeAll(daysDecidedByNewerRows(target, carAvailabilityDao.findByCarId(carId)));
        final List<DateRange> withdrawnChunks = CarAvailabilityCalendarMath.contiguousRanges(days);
        rejectIfReservationsOverlapAnyChunkByCar(carId, withdrawnChunks,
                MessageKeys.CAR_AVAILABILITY_WITHDRAW_CONFLICT);
        for (final DateRange chunk : withdrawnChunks) {
            insertRow(carId, chunk, target, CarAvailability.Kind.WITHDRAWN);
        }
    }

    @Override
    @Transactional
    public CarAvailability applyOwnerWithdrawRangeByCar(
            final long carId,
            final LocalDate startInclusive,
            final LocalDate endInclusive) {
        Objects.requireNonNull(startInclusive, "startInclusive");
        Objects.requireNonNull(endInclusive, "endInclusive");
        if (endInclusive.isBefore(startInclusive)) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER);
        }
        requireOwnerOfCarNotBlocked(carId);

        // Serialize against concurrent booking before the overlap check + WITHDRAWN write.
        carService.lockForReservationWrite(carId);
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
    @Transactional
    public void parseAndApplyWithdrawRange(
            final long carId,
            final String fromInclusive,
            final String untilInclusive) {
        if (fromInclusive == null || fromInclusive.isBlank()
                || untilInclusive == null || untilInclusive.isBlank()) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER);
        }
        final LocalDate start = LocalDate.parse(fromInclusive);
        final LocalDate end = LocalDate.parse(untilInclusive);
        applyOwnerWithdrawRangeByCar(carId, start, end);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, List<AvailabilityPeriod>> getBookableWallAvailabilityPeriodsByCars(
            final Collection<Long> carIds) {
        return carAvailabilityCalendarService.getBookableWallAvailabilityPeriodsByCars(carIds);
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
            final long carId, final LocalDate from, final LocalDate until, final Instant now) {
        return carAvailabilityCalendarService.getBookableSegmentsForRiderDatePickerByCar(carId, from, until, now);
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
        for (int i = 0; i < periods.size(); i++) {
            final LocalDate from = periods.get(i).getStartInclusive();
            if (from.isBefore(minStart)) {
                throw new AvailabilityRiderLeadViolationException(
                        i, "validation.availabilityRow.from.riderLeadTime", minStart, pickupLeadHours);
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
                LocalDate.now(AppTimezone.WALL_ZONE), periods);
    }

    @Override
    @Transactional
    public List<CarAvailability> createListing(
            final long ownerUserId, final long carId, final AvailabilityCreateInput input, final Instant now) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(now, "now");
        requireOwnerOfCarNotBlocked(carId);
        if (carService.isModelPendingValidation(carId)) {
            throw new CarValidationException(MessageKeys.CAR_CREATE_MODEL_PENDING);
        }
        final User owner = userService.getUserById(ownerUserId)
                .orElseThrow(() -> new CarValidationException(MessageKeys.CAR_NOT_FOUND));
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
        carService.lockForReservationWrite(carId);
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new CarValidationException(MessageKeys.CAR_NOT_FOUND));
        if (car.getOwnerId() != ownerUserId) {
            throw new CarValidationException(MessageKeys.CAR_NOT_FOUND);
        }
        // Publishing availability is only meaningful for listings that can return to the market
        // (ACTIVE or PAUSED). DEACTIVATED / LACK_DOC / ADMIN_PAUSED must be restored first.
        // Bookable-segments and POST /reservations still require ACTIVE.
        if (car.getStatus() != Car.Status.ACTIVE && car.getStatus() != Car.Status.PAUSED) {
            throw new CarValidationException(MessageKeys.CAR_INVALID_STATUS_TRANSITION);
        }
        rejectIfReservationsOverlapAnyChunkByCar(
                carId,
                periodsToDateRanges(input.periods()),
                MessageKeys.CAR_AVAILABILITY_PUBLISH_CONFLICT);
        return createCarAvailabilityPeriods(
                carId,
                input.pricePerDay(),
                input.startPointStreet(),
                input.rawStartPointNumber(),
                input.rawNeighborhoodId(),
                input.checkInTime(),
                input.checkOutTime(),
                input.periods(),
                input.periodPrices(),
                input.minimumRentalDays());
    }

    @Override
    @Transactional
    public CarAvailability editAvailability(
            final long ownerUserId,
            final long carId,
            final long availabilityId,
            final AvailabilityCreateInput input,
            final Instant now) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(now, "now");
        final CarAvailability old = requireOfferedRowOfCar(carId, availabilityId);
        validateEditAvailabilityRiderLead(
                input.periods(), input.checkInTime(), now, old.getStartInclusive());
        validatePublicationAvailabilityAgainstWallCalendar(input.periods());
        if (input.periods().isEmpty()) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_REQUIRED);
        }
        final AvailabilityPeriod newPeriod = input.periods().get(0);
        if (newPeriod.getEndInclusive().isBefore(newPeriod.getStartInclusive())) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER);
        }
        // Defense-in-depth: an edit can extend a window or move it forward, which both re-introduce
        // bookable days. Withdrawing is left unguarded: it only reduces bookability.
        requireOwnerOfCarNotBlocked(carId);
        // Serialize against concurrent booking and edits before reading the car's rows.
        carService.lockForReservationWrite(carId);

        // The edit only changes the days this period decides. Days a newer period decides keep that
        // period: neither the withdrawn days nor the new offered rows may cover them.
        final SortedSet<LocalDate> decidedByNewer = daysDecidedByNewerRows(old, carAvailabilityDao.findByCarId(carId));
        final SortedSet<LocalDate> newDays = CarAvailabilityCalendarMath.daysBetween(
                newPeriod.getStartInclusive(), newPeriod.getEndInclusive());
        final SortedSet<LocalDate> removedDays = CarAvailabilityCalendarMath.daysBetween(
                old.getStartInclusive(), old.getEndInclusive());
        removedDays.removeAll(newDays);
        removedDays.removeAll(decidedByNewer);
        newDays.removeAll(decidedByNewer);
        final List<DateRange> removed = CarAvailabilityCalendarMath.contiguousRanges(removedDays);
        rejectIfReservationsOverlapAnyChunkByCar(carId, removed, MessageKeys.CAR_AVAILABILITY_EDIT_CONFLICT);

        final boolean sameDates = newPeriod.getStartInclusive().equals(old.getStartInclusive())
                && newPeriod.getEndInclusive().equals(old.getEndInclusive());
        // A period a reservation was priced with is that reservation's pickup snapshot (address, times):
        // it never changes in place. New terms go in a new row on top of it.
        if (sameDates && !reservationAvailabilityService.isReferencedByReservation(availabilityId)) {
            return carAvailabilityDao.updateTerms(
                    availabilityId,
                    input.pricePerDay(),
                    input.startPointStreet(), input.rawStartPointNumber(),
                    input.rawNeighborhoodId(),
                    input.checkInTime(), input.checkOutTime());
        }
        if (newDays.isEmpty()) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_EDIT_HIDDEN);
        }
        final List<CarAvailability> offered = new ArrayList<>();
        for (final DateRange chunk : CarAvailabilityCalendarMath.contiguousRanges(newDays)) {
            offered.add(carAvailabilityDao.createFullForCar(
                    carId, chunk.start(), chunk.end(), input.pricePerDay(),
                    input.startPointStreet(), input.rawStartPointNumber(), input.rawNeighborhoodId(),
                    input.checkInTime(), input.checkOutTime(), CarAvailability.Kind.OFFERED));
        }
        for (final DateRange chunk : removed) {
            insertRow(carId, chunk, old, CarAvailability.Kind.WITHDRAWN);
        }
        return offered.get(0);
    }

    private CarAvailability requireOfferedRowOfCar(final long carId, final long availabilityId) {
        final CarAvailability row = carAvailabilityDao.findById(availabilityId)
                .orElseThrow(() -> new CarValidationException(MessageKeys.CAR_AVAILABILITY_NOT_FOUND));
        if (row.getCarId() != carId) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_NOT_OWNED);
        }
        if (row.getKind() != CarAvailability.Kind.OFFERED) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_NOT_OFFERED);
        }
        return row;
    }

    /** Days that a row created after {@code row} (offered or withdrawn) already decides. */
    private static SortedSet<LocalDate> daysDecidedByNewerRows(
            final CarAvailability row, final List<CarAvailability> carRows) {
        final SortedSet<LocalDate> days = new TreeSet<>();
        for (final CarAvailability other : carRows) {
            if (other.getId() != row.getId() && CarAvailability.NEWEST_FIRST.compare(other, row) < 0) {
                days.addAll(CarAvailabilityCalendarMath.daysBetween(
                        other.getStartInclusive(), other.getEndInclusive()));
            }
        }
        return days;
    }

    /** The row that offers the first offered day of the range, if any day of it is offered. */
    private static Optional<CarAvailability> firstOfferedRowInRange(
            final List<CarAvailability> carRows, final LocalDate startInclusive, final LocalDate endInclusive) {
        final List<CarAvailability> newestFirst = new ArrayList<>(carRows);
        newestFirst.sort(CarAvailability.NEWEST_FIRST);
        for (LocalDate day = startInclusive; !day.isAfter(endInclusive); day = day.plusDays(1)) {
            final LocalDate current = day;
            final Optional<CarAvailability> deciding = newestFirst.stream()
                    .filter(r -> !current.isBefore(r.getStartInclusive()) && !current.isAfter(r.getEndInclusive()))
                    .findFirst();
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
     * owner of {@code carId} is currently blocked. Used by mutations that could re-introduce a bookable car
     * (create / edit availability). Reads the car through {@link CarService} and the owner through
     * {@link UserService} to respect the "service may only call its own DAO" rule.
     */
    private void requireOwnerOfCarNotBlocked(final long carId) {
        final long ownerId = carService.getCarById(carId)
                .map(c -> c.getOwnerId())
                .orElseThrow(() -> new CarValidationException(MessageKeys.CAR_NOT_FOUND));
        if (userService.getUserById(ownerId).map(u -> u.isBlocked()).orElse(false)) {
            throw new CarValidationException(MessageKeys.CAR_MUTATION_OWNER_BLOCKED);
        }
    }
}
