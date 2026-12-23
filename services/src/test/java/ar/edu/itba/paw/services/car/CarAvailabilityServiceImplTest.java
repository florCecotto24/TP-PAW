package ar.edu.itba.paw.services.car;


import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.SortedSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.persistence.car.CarAvailabilityDao;
import ar.edu.itba.paw.policy.CarAvailabilityCheckInOutPolicy;
import ar.edu.itba.paw.policy.CarAvailabilityPolicy;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.AvailabilityRiderLeadViolationException;
import ar.edu.itba.paw.exception.car.CarAvailabilityNotFoundException;
import ar.edu.itba.paw.exception.car.CarAvailabilityNothingToWithdrawException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.car.AvailabilityCreateInput;
import ar.edu.itba.paw.models.dto.car.AvailabilityPatchCommand;
import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;
import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.UserReadinessService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.util.CarAvailabilityCalendarMath;
import ar.edu.itba.paw.util.CarAvailabilityCalendarMath.DateRange;

@ExtendWith(MockitoExtension.class)
public class CarAvailabilityServiceImplTest {

    @Mock
    private CarAvailabilityDao carAvailabilityDao;

    @Mock
    private ReservationService reservationService;

    @Mock
    private ReservationTimingPolicy reservationTimingPolicy;

    @Mock
    private CarAvailabilityPolicy carAvailabilityPolicy;

    @Mock
    private CarAvailabilityCheckInOutPolicy carAvailabilityCheckInOutPolicy;

    @Mock
    private CarService carService;

    @Mock
    private UserService userService;

    @Mock
    private UserReadinessService userReadinessService;

    @Mock
    private CarAvailabilityCalendarService carAvailabilityCalendarService;

    @Mock
    private ReservationAvailabilityService reservationAvailabilityService;

    private CarAvailabilityServiceImpl carAvailabilityService;

    @BeforeEach
    void setUp() {
        carAvailabilityService = serviceAt(NOW);
    }

    private CarAvailabilityServiceImpl serviceAt(final Instant now) {
        return new CarAvailabilityServiceImpl(
                carAvailabilityDao, reservationService, carService, userService, userReadinessService,
                reservationTimingPolicy, carAvailabilityPolicy, carAvailabilityCalendarService,
                reservationAvailabilityService, carAvailabilityCheckInOutPolicy, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static final long CAR_ID = 42L;
    private static final BigDecimal PRICE = new BigDecimal("100.00");
    private static final LocalTime CHECK_IN = LocalTime.of(10, 0);
    private static final LocalTime CHECK_OUT = LocalTime.of(18, 0);

    private static Car car(final long id) {
        return Car.builder()
                .id(id)
                .owner(User.identities(5L, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
    }

    private static CarAvailability buildAvailability(
            final long id,
            final long carId,
            final LocalDate start,
            final LocalDate end,
            final CarAvailability.Kind kind) {
        return CarAvailability.builder()
                .id(id)
                .car(car(carId))
                .startInclusive(start)
                .endInclusive(end)
                .dayPrice(PRICE)
                .startPointStreet("Street")
                .checkInTime(CHECK_IN)
                .checkOutTime(CHECK_OUT)
                .kind(kind)
                .build();
    }

    @Test
    public void testFindByCarIdReturnsListFromDao() {
        final CarAvailability a = buildAvailability(1L, CAR_ID,
                LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 10), CarAvailability.Kind.OFFERED);
        final CarAvailability b = buildAvailability(2L, CAR_ID,
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15), CarAvailability.Kind.OFFERED);
        Mockito.when(carAvailabilityDao.findByCarId(CAR_ID)).thenReturn(List.of(a, b));

        final List<CarAvailability> result = carAvailabilityService.findByCarId(CAR_ID);

        Assertions.assertEquals(2, result.size());
        Assertions.assertEquals(a, result.get(0));
        Assertions.assertEquals(b, result.get(1));
    }

    @Test
    public void testFindByCarIdsEndingOnOrAfterReturnsListFromDao() {
        final List<Long> ids = List.of(10L, 20L);
        final LocalDate minEnd = LocalDate.of(2026, 7, 1);
        final CarAvailability row = buildAvailability(3L, 10L,
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 8, 1), CarAvailability.Kind.OFFERED);
        Mockito.when(carAvailabilityDao.findByCarIdsEndingOnOrAfter(ids, minEnd)).thenReturn(List.of(row));

        final List<CarAvailability> result =
                carAvailabilityService.findByCarIdsEndingOnOrAfter(ids, minEnd);

        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(row, result.get(0));
    }

    @Test
    public void testFindCurrentByCarReturnsThePageOfTheDao() {
        // 1.Arrange
        final CarAvailability row = buildAvailability(3L, CAR_ID, aug(1), aug(10), CarAvailability.Kind.OFFERED);
        Mockito.when(carAvailabilityDao.findCurrentByCar(CAR_ID, aug(5), aug(20), 1, 4))
                .thenReturn(new Page<>(List.of(row), 1, 4, 5));

        // 2.Act
        final Page<CarAvailability> page = carAvailabilityService.findCurrentByCar(CAR_ID, aug(5), aug(20), 1, 4);

        // 3.Assert
        Assertions.assertEquals(List.of(row), page.getContent());
        Assertions.assertEquals(5, page.getTotalItems());
    }

    @Test
    public void testFindCurrentByCarRejectsARangeThatEndsBeforeItStarts() {
        // 1.Arrange + 2.Act
        final CarValidationException thrown = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.findCurrentByCar(CAR_ID, aug(5), aug(4), 0, 4));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER, thrown.getMessageCode());
    }

    // ---- Edits and withdrawals of a period that a newer period partly covers ----

    private static final OffsetDateTime OLDER = OffsetDateTime.of(2030, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC);
    private static final OffsetDateTime NEWER = OLDER.plusDays(1);
    private static final BigDecimal NEW_PRICE = new BigDecimal("120.00");
    private static final Instant NOW = OLDER.toInstant();
    private static final LocalDate TODAY = LocalDate.of(2030, 1, 1);
    private static final Neighborhood NEIGHBORHOOD = new Neighborhood(7L, "Palermo");

    private static LocalDate aug(final int day) {
        return LocalDate.of(2030, 8, day);
    }

    private static CarAvailability row(
            final long id, final LocalDate start, final LocalDate end, final OffsetDateTime createdAt) {
        return CarAvailability.builder()
                .id(id).car(car(CAR_ID)).startInclusive(start).endInclusive(end)
                .dayPrice(PRICE).startPointStreet("Street").neighborhood(NEIGHBORHOOD).checkInTime(CHECK_IN).checkOutTime(CHECK_OUT)
                .kind(CarAvailability.Kind.OFFERED).createdAt(createdAt)
                .build();
    }

    private static AvailabilityPatchCommand editTo(final LocalDate start, final LocalDate end) {
        return AvailabilityPatchCommand.builder().dayPrice(NEW_PRICE).startDate(start).endDate(end).build();
    }

    private static AvailabilityCreateInput newPeriod(final LocalDate start, final LocalDate end) {
        return new AvailabilityCreateInput(NEW_PRICE, "Street", null, NEIGHBORHOOD.getId(), CHECK_IN, CHECK_OUT,
                List.of(AvailabilityPeriod.of(start, end)), List.of(NEW_PRICE));
    }

    private void givenCarRows(final CarAvailability... rows) {
        Mockito.when(carAvailabilityDao.findByCarId(CAR_ID)).thenReturn(List.of(rows));
    }

    private void givenLockedPeriod(final CarAvailability period, final boolean usedByAReservation) {
        final long id = period.getId();
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, id)).thenReturn(Optional.of(period));
        Mockito.when(reservationAvailabilityService.isReferencedByReservation(id)).thenReturn(usedByAReservation);
    }

    private void givenTheCarExists() {
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(Mockito.mock(Car.class)));
    }

    private void givenTheCarIs(final Car.Status status) {
        final Car car = Mockito.mock(Car.class);
        Mockito.when(car.getStatus()).thenReturn(status);
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));
    }

    private Car givenOwnerNotBlocked() {
        final Car car = car(CAR_ID);
        final User owner = Mockito.mock(User.class);
        Mockito.when(owner.isBlocked()).thenReturn(false);
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));
        Mockito.when(userService.getUserById(5L)).thenReturn(Optional.of(owner));
        return car;
    }

    /** The car of an owner in good standing, with a model and that status. */
    private Car givenTheCarOfTheOwnerIs(final Car.Status status) {
        final Car car = givenOwnerNotBlocked();
        car.setStatus(status);
        car.setCarModel(model(true));
        return car;
    }

    private void givenOwnerWithCbu() {
        final Car car = car(CAR_ID);
        final User owner = User.identities(5L, "o@test.com", "O", "O");
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));
        Mockito.when(userService.getUserById(5L)).thenReturn(Optional.of(owner));
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(true);
    }

    private static CarModel model(final boolean validated) {
        return CarModel.builder()
                .id(1L)
                .brand(CarBrand.builder().id(1L).name("Toyota").validated(true).build())
                .name("Corolla")
                .type(Car.Type.SEDAN)
                .validated(validated)
                .build();
    }

    private void givenOwnerCanPublish(final int minimumRentalDays) {
        final Car car = Car.builder()
                .id(CAR_ID)
                .owner(User.identities(5L, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .minimumRentalDays(minimumRentalDays)
                .build();
        car.setCarModel(model(true));
        final User owner = Mockito.mock(User.class);
        Mockito.when(owner.isBlocked()).thenReturn(false);
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));
        Mockito.when(userService.getUserById(5L)).thenReturn(Optional.of(owner));
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(true);
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);
    }

    private CarAvailability givenInsert(
            final LocalDate start, final LocalDate end, final BigDecimal price, final CarAvailability.Kind kind) {
        final CarAvailability inserted = row(100L + start.getDayOfMonth(), start, end, NEWER.plusDays(1));
        Mockito.when(carAvailabilityDao.createFullForCar(
                        CAR_ID, start, end, price, "Street", null, NEIGHBORHOOD.getId(), CHECK_IN, CHECK_OUT, kind))
                .thenReturn(inserted);
        return inserted;
    }

    private CarAvailability givenUpdate(final CarAvailability period, final LocalDate start, final LocalDate end) {
        final CarAvailability updated = row(period.getId(), start, end, period.getCreatedAt());
        Mockito.when(carAvailabilityDao.update(period.getId(), start, end, NEW_PRICE, "Street", null, NEIGHBORHOOD.getId(),
                        CHECK_IN, CHECK_OUT))
                .thenReturn(Optional.of(updated));
        return updated;
    }

    @Test
    public void testEditingTheDatesOfAPeriodAReservationUsesLeavesTheDaysANewerPeriodDecides() {
        // 1. Arrange - period 1 offers August; period 2, created later, decides 10-15
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        givenCarRows(period, row(2L, aug(10), aug(15), NEWER));
        givenLockedPeriod(period, true);
        givenOwnerNotBlocked();
        // Strict stubs: a row over 10-15 would not match.
        final CarAvailability firstOffered = givenInsert(aug(1), aug(9), NEW_PRICE, CarAvailability.Kind.OFFERED);
        givenInsert(aug(16), aug(30), NEW_PRICE, CarAvailability.Kind.OFFERED);
        givenInsert(aug(31), aug(31), PRICE, CarAvailability.Kind.WITHDRAWN);

        // 2. Act - the owner shortens the period by one day
        final CarAvailability result = carAvailabilityService.editAvailability(
                CAR_ID, 1L, editTo(aug(1), aug(30)));

        // 3. Assert
        Assertions.assertSame(firstOffered, result);
    }

    @Test
    public void testEditingThePricesOfAPeriodAReservationUsesAddsARowOnTop() {
        // 1. Arrange - a reservation was priced with the period, so it is that reservation's pickup snapshot
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        givenCarRows(period);
        givenLockedPeriod(period, true);
        givenOwnerNotBlocked();
        final CarAvailability onTop = givenInsert(aug(1), aug(31), NEW_PRICE, CarAvailability.Kind.OFFERED);

        // 2. Act - same dates, new price
        final CarAvailability result = carAvailabilityService.editAvailability(
                CAR_ID, 1L, editTo(aug(1), aug(31)));

        // 3. Assert - a new row; the period itself keeps its terms
        Assertions.assertSame(onTop, result);
        Assertions.assertEquals(PRICE, period.getDayPriceValue());
    }

    @Test
    public void testEditingAPeriodNoReservationUsesKeepsItsRow() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        givenCarRows(period);
        givenLockedPeriod(period, false);
        givenOwnerNotBlocked();
        final CarAvailability updated = givenUpdate(period, aug(1), aug(20));

        // 2. Act - nothing is under the days it drops, so no row is inserted (it would come back as null)
        final CarAvailability result = carAvailabilityService.editAvailability(
                CAR_ID, 1L, editTo(aug(1), aug(20)));

        // 3. Assert
        Assertions.assertSame(updated, result);
    }

    @Test
    public void testEditingInPlaceCoversTheDroppedDaysAnOlderPeriodWouldOfferAgain() {
        // 1. Arrange - under August, an older period on days 15 to 25
        final CarAvailability period = row(2L, aug(1), aug(31), NEWER);
        givenCarRows(row(1L, aug(15), aug(25), OLDER), period);
        givenLockedPeriod(period, false);
        givenOwnerNotBlocked();
        final CarAvailability updated = givenUpdate(period, aug(1), aug(20));
        givenInsert(aug(21), aug(25), PRICE, CarAvailability.Kind.WITHDRAWN);

        // 2. Act - the unused stub of the WITHDRAWN row would fail the test
        final CarAvailability result = carAvailabilityService.editAvailability(
                CAR_ID, 2L, editTo(aug(1), aug(20)));

        // 3. Assert
        Assertions.assertSame(updated, result);
    }

    @Test
    public void testExtendingAPeriodOverDaysWithActiveReservationsIsAConflict() {
        // 1. Arrange - a newer period takes over the last days of an older one a reservation was priced with
        final CarAvailability period = row(2L, aug(1), aug(9), NEWER);
        givenCarRows(row(1L, aug(10), aug(20), OLDER), period);
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 2L)).thenReturn(Optional.of(period));
        givenTheCarOfTheOwnerIs(Car.Status.ACTIVE);
        givenReservationFromThe12thToThe14thWhenLookingUpThe10thToThe15th();

        // 2. Act
        final ReservationConflictException ex = Assertions.assertThrows(ReservationConflictException.class,
                () -> carAvailabilityService.editAvailability(
                        CAR_ID, 2L, AvailabilityPatchCommand.builder().endDate(aug(15)).build()));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_PUBLISH_CONFLICT, ex.getMessageCode());
    }

    @Test
    public void testThePriceOfAPeriodWithActiveReservationsOnItsOwnDaysCanStillChange() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        givenCarRows(period);
        givenLockedPeriod(period, false);
        givenOwnerNotBlocked();
        final CarAvailability updated = givenUpdate(period, aug(1), aug(31));

        // 2. Act - no day is added or dropped, so reservations are not looked up
        final CarAvailability result = carAvailabilityService.editAvailability(
                CAR_ID, 1L, editTo(aug(1), aug(31)));

        // 3. Assert
        Assertions.assertSame(updated, result);
    }

    @Test
    public void testExtendingAPeriodOfACarAnAdminPausedIsRejected() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(1), aug(9), OLDER);
        givenCarRows(period);
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));
        givenTheCarOfTheOwnerIs(Car.Status.ADMIN_PAUSED);

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.editAvailability(
                        CAR_ID, 1L, AvailabilityPatchCommand.builder().endDate(aug(15)).build()));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_INVALID_STATUS_TRANSITION, ex.getMessageCode());
    }

    @Test
    public void testExtendingAPeriodOfACarWithAPendingModelIsRejected() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(1), aug(9), OLDER);
        givenCarRows(period);
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));
        final Car car = givenTheCarOfTheOwnerIs(Car.Status.ACTIVE);
        car.setCarModel(model(false));

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.editAvailability(
                        CAR_ID, 1L, AvailabilityPatchCommand.builder().endDate(aug(15)).build()));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_CREATE_MODEL_PENDING, ex.getMessageCode());
    }

    private void givenReservationFromThe12thToThe14thWhenLookingUpThe10thToThe15th() {
        final BlockingReservationProjection reservation = Mockito.mock(BlockingReservationProjection.class);
        Mockito.when(reservation.getStartDate()).thenReturn(OffsetDateTime.parse("2030-08-12T10:00:00-03:00"));
        Mockito.when(reservation.getEndDate()).thenReturn(OffsetDateTime.parse("2030-08-14T18:00:00-03:00"));
        Mockito.when(reservationService.findBlockingReservationsByCarIdInRange(
                        CAR_ID, OffsetDateTime.parse("2030-08-10T00:00:00-03:00"),
                        OffsetDateTime.parse("2030-08-16T00:00:00-03:00")))
                .thenReturn(List.of(reservation));
    }

    @Test
    public void testEditingToDatesANewerPeriodCoversEntirelyIsRejected() {
        // 1. Arrange - a new start date is checked against the pickup lead time
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        givenCarRows(period, row(2L, aug(10), aug(15), NEWER));
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);
        givenOwnerNotBlocked();

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.editAvailability(CAR_ID, 1L, editTo(aug(10), aug(15))));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_EDIT_HIDDEN, ex.getMessageCode());
    }

    @Test
    public void testEditingOneFieldKeepsWhatAnotherEditChangedWhileItWaitedForTheLock() {
        // 1. Arrange - the period costs 100 until the lock is granted; by then another edit has set NEW_PRICE
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        givenCarRows(period);
        givenLockedPeriod(period, false);
        givenOwnerNotBlocked();
        Mockito.doAnswer(lock -> {
            period.change(aug(1), aug(31), NEW_PRICE, "Street", null, NEIGHBORHOOD, CHECK_IN, CHECK_OUT, NEWER);
            return null;
        }).when(carService).lockForStatusWrite(CAR_ID);
        final CarAvailability updated = givenUpdate(period, aug(1), aug(20));

        // 2. Act - strict stubs: an update with the old price would not match
        final CarAvailability result = carAvailabilityService.editAvailability(
                CAR_ID, 1L, AvailabilityPatchCommand.builder().endDate(aug(20)).build());

        // 3. Assert
        Assertions.assertSame(updated, result);
    }

    @Test
    public void testEditingTheEndBeforeTheStartThePeriodKeepsIsRejected() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(10), aug(20), OLDER);
        givenOwnerNotBlocked();
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.editAvailability(
                        CAR_ID, 1L, AvailabilityPatchCommand.builder().endDate(aug(9)).build()));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER, ex.getMessageCode());
    }

    @Test
    public void testShorteningAPeriodBelowTheMinimumOfTheCarIsRejected() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(10), aug(20), OLDER);
        period.getCar().setMinimumRentalDays(5);
        givenOwnerNotBlocked();
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.editAvailability(
                        CAR_ID, 1L, AvailabilityPatchCommand.builder().endDate(aug(13)).build()));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD, ex.getMessageCode());
    }

    @Test
    public void testAMinimumLongerThanAPeriodStillOfferedIsRejected() {
        // 1. Arrange
        givenRowsFromToday(row(1L, aug(1), aug(31), OLDER), row(2L, aug(10), aug(12), NEWER));

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.requireMinimumFitsPeriods(CAR_ID, 4));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD, ex.getMessageCode());
        Assertions.assertArrayEquals(new Object[]{4}, ex.getMessageArgs());
    }

    @Test
    public void testAMinimumIsNotComparedWithAPeriodCoveredByNewerOnes() {
        // 1. Arrange - period 2 decides every day of period 1
        givenRowsFromToday(row(1L, aug(10), aug(12), OLDER), row(2L, aug(1), aug(31), NEWER));

        // 2. Act / 3. Assert
        Assertions.assertDoesNotThrow(() -> carAvailabilityService.requireMinimumFitsPeriods(CAR_ID, 4));
    }

    @Test
    public void testAMinimumIsNotComparedWithAPeriodWhoseDaysLeftAreWithdrawn() {
        // 1. Arrange - only the last day of the period is left, and it is withdrawn
        final CarAvailability withdrawn = CarAvailability.builder()
                .id(2L).car(car(CAR_ID)).startInclusive(TODAY).endInclusive(TODAY)
                .kind(CarAvailability.Kind.WITHDRAWN).createdAt(NEWER)
                .build();
        givenRowsFromToday(row(1L, TODAY.minusDays(1), TODAY, OLDER), withdrawn);

        // 2. Act / 3. Assert
        Assertions.assertDoesNotThrow(() -> carAvailabilityService.requireMinimumFitsPeriods(CAR_ID, 4));
    }

    private void givenRowsFromToday(final CarAvailability... rows) {
        Mockito.when(carAvailabilityDao.findByCarIdsEndingOnOrAfter(List.of(CAR_ID), TODAY)).thenReturn(List.of(rows));
    }

    @Test
    public void testThePriceOfAPeriodShorterThanTheMinimumCanStillChange() {
        // 1. Arrange - a period stored before the minimum was checked against it: only the dates must check it
        final CarAvailability period = row(1L, aug(10), aug(12), OLDER);
        period.getCar().setMinimumRentalDays(5);
        givenCarRows(period);
        givenLockedPeriod(period, false);
        givenOwnerNotBlocked();
        final CarAvailability updated = givenUpdate(period, aug(10), aug(12));

        // 2. Act
        final CarAvailability result = carAvailabilityService.editAvailability(
                CAR_ID, 1L, AvailabilityPatchCommand.builder().dayPrice(NEW_PRICE).build());

        // 3. Assert
        Assertions.assertSame(updated, result);
    }

    @Test
    public void testEditingTheCheckOutIsValidatedAgainstTheCheckInThePeriodKeeps() {
        // 1. Arrange
        final LocalTime tooEarly = LocalTime.of(9, 0);
        final CarAvailability period = row(1L, aug(10), aug(20), OLDER);
        givenOwnerNotBlocked();
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));
        Mockito.doThrow(new CarValidationException(MessageKeys.CAR_AVAILABILITY_CHECKOUT_NOT_AFTER_CHECKIN))
                .when(carAvailabilityCheckInOutPolicy).validateTimes(CHECK_IN, tooEarly);

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.editAvailability(
                        CAR_ID, 1L, AvailabilityPatchCommand.builder().checkOutTime(tooEarly).build()));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_CHECKOUT_NOT_AFTER_CHECKIN, ex.getMessageCode());
    }

    @Test
    public void testEditingAPeriodWithoutNeighborhoodAsksForOne() {
        // 1. Arrange
        final CarAvailability period =
                buildAvailability(1L, CAR_ID, aug(10), aug(20), CarAvailability.Kind.OFFERED);
        givenOwnerNotBlocked();
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.editAvailability(
                        CAR_ID, 1L, AvailabilityPatchCommand.builder().dayPrice(NEW_PRICE).build()));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_PICKUP_LOCATION_REQUIRED, ex.getMessageCode());
    }

    @Test
    public void testAddingAPeriodAsLongAsTheMinimumRentalDaysOfTheCarOffersIt() {
        // 1. Arrange
        givenOwnerCanPublish(3);
        final CarAvailability offered = givenInsert(aug(1), aug(3), NEW_PRICE, CarAvailability.Kind.OFFERED);

        // 2. Act
        final List<CarAvailability> created =
                carAvailabilityService.createListing(5L, CAR_ID, newPeriod(aug(1), aug(3)));

        // 3. Assert
        Assertions.assertEquals(List.of(offered), created);
    }

    @Test
    public void testAddingAPeriodToACarThatLostItsModelBeforeTheLockIsRejected() {
        // 1. Arrange - an admin rejects the model while the publication waits for the lock
        givenOwnerWithCbu();
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);
        final Car withoutModel = car(CAR_ID);
        Mockito.doAnswer(lock -> {
            Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(withoutModel));
            return null;
        }).when(carService).lockForStatusWrite(CAR_ID);

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.createListing(5L, CAR_ID, newPeriod(aug(1), aug(3))));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_ACTIVATE_MODEL_REQUIRED, ex.getMessageCode());
    }

    @Test
    public void testAddingAPeriodToACarWithAPendingModelIsRejected() {
        // 1. Arrange
        givenOwnerWithCbu();
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);
        final Car car = carService.getCarById(CAR_ID).orElseThrow();
        car.setCarModel(model(false));

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.createListing(5L, CAR_ID, newPeriod(aug(1), aug(3))));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_CREATE_MODEL_PENDING, ex.getMessageCode());
    }

    @Test
    public void testAddingAPeriodShorterThanTheMinimumRentalDaysOfTheCarIsRejected() {
        // 1. Arrange
        givenOwnerCanPublish(3);

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.createListing(5L, CAR_ID, newPeriod(aug(1), aug(2))));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD, ex.getMessageCode());
        Assertions.assertArrayEquals(new Object[]{3}, ex.getMessageArgs());
    }

    @Test
    public void testAPeriodDecidesTheDaysNoNewerOneCovers() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        final List<CarAvailability> rows = List.of(period, row(2L, aug(10), aug(15), NEWER));

        // 2. Act
        final SortedSet<LocalDate> days = CarAvailabilityServiceImpl.daysDecidedBy(period, rows);

        // 3. Assert
        Assertions.assertEquals(
                List.of(aug(1) + "/" + aug(9), aug(16) + "/" + aug(31)),
                rangesOf(CarAvailabilityCalendarMath.contiguousRanges(days)));
    }

    @Test
    public void testWithdrawingAPeriodOnlyCoversTheDaysAnOlderOneWouldOfferAgain() {
        // 1. Arrange - under August there is an older period on days 20 to 25, and a withdrawal on 22 and 23
        final CarAvailability period = row(3L, aug(1), aug(31), NEWER);
        final CarAvailability withdrawn = CarAvailability.builder()
                .id(2L).car(Mockito.mock(Car.class)).startInclusive(aug(22)).endInclusive(aug(23))
                .kind(CarAvailability.Kind.WITHDRAWN).createdAt(OLDER)
                .build();
        final List<CarAvailability> rowsLeft = List.of(row(1L, aug(20), aug(25), OLDER), withdrawn);

        // 2. Act
        final List<DateRange> toWithdraw = CarAvailabilityServiceImpl.offeredRanges(
                CarAvailabilityServiceImpl.daysDecidedBy(period, rowsLeft), rowsLeft);

        // 3. Assert
        Assertions.assertEquals(
                List.of(aug(20) + "/" + aug(21), aug(24) + "/" + aug(25)), rangesOf(toWithdraw));
    }

    private static List<String> rangesOf(final List<DateRange> ranges) {
        return ranges.stream()
                .map(range -> range.start() + "/" + range.end())
                .collect(Collectors.toList());
    }

    @Test
    public void testWithdrawingAPeriodWithActiveReservationsIsAConflict() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        givenTheCarExists();
        Mockito.when(carAvailabilityDao.findByCarId(CAR_ID)).thenReturn(List.of(period));
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));
        final BlockingReservationProjection reservation = Mockito.mock(BlockingReservationProjection.class);
        Mockito.when(reservation.getStartDate()).thenReturn(OffsetDateTime.parse("2030-08-10T13:00:00Z"));
        Mockito.when(reservation.getEndDate()).thenReturn(OffsetDateTime.parse("2030-08-12T21:00:00Z"));
        Mockito.when(reservationService.findBlockingReservationsByCarIdInRange(
                        Mockito.eq(CAR_ID), Mockito.any(), Mockito.any()))
                .thenReturn(List.of(reservation));

        // 2. Act
        final ReservationConflictException ex = Assertions.assertThrows(ReservationConflictException.class,
                () -> carAvailabilityService.applyOwnerWithdrawByCar(CAR_ID, 1L));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_WITHDRAW_CONFLICT, ex.getMessageCode());
    }

    @Test
    public void testWithdrawingARangeCopiesTheTermsOfItsFirstOfferedDay() {
        // 1. Arrange — the range starts on days no period offers; a row priced 0 would break the price check
        givenCarRows(row(1L, aug(5), aug(10), OLDER));
        givenOwnerNotBlocked();
        final CarAvailability inserted = givenInsert(aug(1), aug(10), PRICE, CarAvailability.Kind.WITHDRAWN);

        // 2. Act
        final CarAvailability result = carAvailabilityService.applyOwnerWithdrawRangeByCar(CAR_ID, aug(1), aug(10));

        // 3. Assert
        Assertions.assertSame(inserted, result);
    }

    @Test
    public void testWithdrawingARangeThatEndsAfterTheHorizonIsRejected() {
        // 1. Arrange
        givenTheCarExists();
        Mockito.doThrow(new CarValidationException(MessageKeys.CAR_AVAILABILITY_BEYOND_PUBLISH_HORIZON, 365))
                .when(carAvailabilityPolicy)
                .validateEndWithinHorizon(LocalDate.of(2030, 1, 1), aug(10));

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.applyOwnerWithdrawRangeByCar(CAR_ID, aug(1), aug(10)));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_BEYOND_PUBLISH_HORIZON, ex.getMessageCode());
    }

    @Test
    public void testWithdrawingARangeWithNoOfferedDayIsRejected() {
        // 1. Arrange — a newer withdrawal already masks the only period of the range
        final CarAvailability withdrawn = CarAvailability.builder()
                .id(2L).car(Mockito.mock(Car.class)).startInclusive(aug(1)).endInclusive(aug(20))
                .kind(CarAvailability.Kind.WITHDRAWN).createdAt(NEWER)
                .build();
        givenCarRows(row(1L, aug(5), aug(10), OLDER), withdrawn);
        givenOwnerNotBlocked();

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarAvailabilityNothingToWithdrawException.class,
                () -> carAvailabilityService.applyOwnerWithdrawRangeByCar(CAR_ID, aug(5), aug(10)));
    }

    @Test
    public void testWithdrawingAPeriodThatIsNotCurrentIsNotFound() {
        // 1. Arrange
        givenTheCarExists();
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarAvailabilityNotFoundException.class,
                () -> carAvailabilityService.applyOwnerWithdrawByCar(CAR_ID, 1L));
    }

    @Test
    public void testEditingAPeriodThatIsNotCurrentIsNotFound() {
        // 1. Arrange
        givenOwnerNotBlocked();
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarAvailabilityNotFoundException.class,
                () -> carAvailabilityService.editAvailability(CAR_ID, 1L, editTo(aug(1), aug(31))));
    }

    // ---- The hour comes from the clock ----

    @Test
    public void testAddingAPeriodThatStartsInsideThePickupLeadIsRejected() {
        // 1. Arrange - 9:00 on August 1 in Argentina, with 24 hours of lead: August 2 at 10:00 is the first pickup
        givenOwnerWithCbu();
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);
        final CarAvailabilityServiceImpl service = serviceAt(Instant.parse("2030-08-01T12:00:00Z"));

        // 2. Act
        final AvailabilityRiderLeadViolationException ex = Assertions.assertThrows(
                AvailabilityRiderLeadViolationException.class,
                () -> service.createListing(5L, CAR_ID, newPeriod(aug(1), aug(10))));

        // 3. Assert
        Assertions.assertArrayEquals(new Object[]{aug(2), 24}, ex.getMessageArgs());
    }

    @Test
    public void testEditingTheStartIntoThePickupLeadIsRejected() {
        // 1. Arrange - 9:00 on August 1 in Argentina, with 24 hours of lead
        final CarAvailability period = row(1L, aug(10), aug(20), OLDER);
        givenOwnerNotBlocked();
        Mockito.when(carAvailabilityDao.reloadCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);
        final CarAvailabilityServiceImpl service = serviceAt(Instant.parse("2030-08-01T12:00:00Z"));

        // 2. Act / 3. Assert
        Assertions.assertThrows(AvailabilityRiderLeadViolationException.class,
                () -> service.editAvailability(CAR_ID, 1L, editTo(aug(1), aug(20))));
    }

    @Test
    public void testTheHorizonOfAWithdrawalIsCountedFromTheDayInArgentina() {
        // 1. Arrange - August 2 in UTC, still August 1 in Argentina
        givenTheCarExists();
        Mockito.doThrow(new CarValidationException(MessageKeys.CAR_AVAILABILITY_BEYOND_PUBLISH_HORIZON, 365))
                .when(carAvailabilityPolicy).validateEndWithinHorizon(aug(1), aug(10));
        final CarAvailabilityServiceImpl service = serviceAt(Instant.parse("2030-08-02T02:00:00Z"));

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> service.applyOwnerWithdrawRangeByCar(CAR_ID, aug(5), aug(10)));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_BEYOND_PUBLISH_HORIZON, ex.getMessageCode());
    }

    @Test
    public void testTheBookableSegmentsAreTheOnesOfTheCurrentTime() {
        // 1. Arrange - strict stubs: the calendar asked for another moment would not match
        givenTheCarIs(Car.Status.ACTIVE);
        final BookableSegmentProjection segment = Mockito.mock(BookableSegmentProjection.class);
        Mockito.when(carAvailabilityCalendarService.getBookableSegmentsForRiderDatePickerByCar(
                CAR_ID, aug(1), aug(31), NOW)).thenReturn(List.of(segment));

        // 2. Act
        final List<BookableSegmentProjection> segments =
                carAvailabilityService.getBookableSegmentsForRiderDatePickerByCar(CAR_ID, aug(1), aug(31));

        // 3. Assert
        Assertions.assertEquals(List.of(segment), segments);
    }

    @ParameterizedTest
    @EnumSource(value = Car.Status.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
    public void testACarThatIsNotActiveHasNoBookableSegments(final Car.Status status) {
        // 1. Arrange - the calendar would find days: it does not look at the status
        givenTheCarIs(status);
        Mockito.lenient().when(carAvailabilityCalendarService.getBookableSegmentsForRiderDatePickerByCar(
                CAR_ID, null, null, NOW)).thenReturn(List.of(Mockito.mock(BookableSegmentProjection.class)));

        // 2. Act
        final List<BookableSegmentProjection> segments =
                carAvailabilityService.getBookableSegmentsForRiderDatePickerByCar(CAR_ID, null, null);

        // 3. Assert
        Assertions.assertEquals(List.of(), segments);
    }

    // ---- A car that does not exist ----

    @Test
    public void testTheBookableSegmentsOfAMissingCarAreNotFound() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> carAvailabilityService.getBookableSegmentsForRiderDatePickerByCar(CAR_ID, null, null));
    }

    @Test
    public void testAddingAPeriodToACarOfABlockedOwnerIsRejected() {
        // 1. Arrange
        final Car car = Mockito.mock(Car.class);
        Mockito.when(car.getOwnerId()).thenReturn(5L);
        final User owner = Mockito.mock(User.class);
        Mockito.when(owner.isBlocked()).thenReturn(true);
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));
        Mockito.when(userService.getUserById(5L)).thenReturn(Optional.of(owner));

        // 2. Act
        final CarValidationException thrown = Assertions.assertThrows(CarValidationException.class,
                () -> carAvailabilityService.createListing(5L, CAR_ID, newPeriod(aug(1), aug(3))));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_MUTATION_OWNER_BLOCKED, thrown.getMessageCode());
    }

    @Test
    public void testAddingAPeriodToAMissingCarIsNotFound() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> carAvailabilityService.createListing(5L, CAR_ID, newPeriod(aug(1), aug(3))));
    }

    @Test
    public void testAddingAPeriodToACarOfSomeoneElseIsNotFound() {
        // 1. Arrange - user 6 may publish, but the car is of user 5
        final User stranger = User.identities(6L, "s@test.com", "S", "S");
        final Car car = car(CAR_ID);
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));
        Mockito.when(userService.getUserById(5L)).thenReturn(Optional.of(User.identities(5L, "o@test.com", "O", "O")));
        Mockito.when(userService.getUserById(6L)).thenReturn(Optional.of(stranger));
        Mockito.when(userReadinessService.hasValidCbu(stranger)).thenReturn(true);
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> carAvailabilityService.createListing(6L, CAR_ID, newPeriod(aug(1), aug(3))));
    }

    @Test
    public void testEditingAPeriodOfAMissingCarIsNotFound() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> carAvailabilityService.editAvailability(CAR_ID, 1L, editTo(aug(1), aug(31))));
    }

    @Test
    public void testWithdrawingAPeriodOfAMissingCarIsNotFound() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> carAvailabilityService.applyOwnerWithdrawByCar(CAR_ID, 1L));
    }

    @Test
    public void testWithdrawingARangeOfAMissingCarIsNotFoundBeforeLookingAtItsDates() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert - dates out of order, which a car that exists rejects
        Assertions.assertThrows(CarNotFoundException.class,
                () -> carAvailabilityService.applyOwnerWithdrawRangeByCar(CAR_ID, aug(10), aug(1)));
    }

    // ---- Reading one row ----

    @Test
    public void testGetCurrentForCarReturnsTheCurrentPeriod() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        Mockito.when(carAvailabilityDao.findCurrentById(CAR_ID, 1L)).thenReturn(Optional.of(period));

        // 2. Act
        final CarAvailability result = carAvailabilityService.getCurrentForCar(CAR_ID, 1L);

        // 3. Assert
        Assertions.assertSame(period, result);
    }

    @Test
    public void testGetStoredForCarReturnsAWithdrawal() {
        // 1. Arrange
        final CarAvailability withdrawn = buildAvailability(1L, CAR_ID, aug(1), aug(31), CarAvailability.Kind.WITHDRAWN);
        givenNotCurrent(withdrawn);

        // 2. Act
        final CarAvailability result = carAvailabilityService.getStoredForCar(CAR_ID, 1L);

        // 3. Assert
        Assertions.assertSame(withdrawn, result);
    }

    @Test
    public void testGetStoredForCarReturnsACoveredPeriodAReservationUses() {
        // 1. Arrange
        final CarAvailability period = row(1L, aug(1), aug(31), OLDER);
        givenNotCurrent(period);
        Mockito.when(reservationAvailabilityService.isReferencedByReservation(1L)).thenReturn(true);

        // 2. Act
        final CarAvailability result = carAvailabilityService.getStoredForCar(CAR_ID, 1L);

        // 3. Assert
        Assertions.assertSame(period, result);
    }

    @Test
    public void testGetStoredForCarDoesNotFindACoveredPeriodNoReservationUses() {
        // 1. Arrange
        givenNotCurrent(row(1L, aug(1), aug(31), OLDER));
        Mockito.when(reservationAvailabilityService.isReferencedByReservation(1L)).thenReturn(false);

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarAvailabilityNotFoundException.class,
                () -> carAvailabilityService.getStoredForCar(CAR_ID, 1L));
    }

    @Test
    public void testGetStoredForCarDoesNotFindAWithdrawalOfAnotherCar() {
        // 1. Arrange
        final CarAvailability withdrawn =
                buildAvailability(1L, CAR_ID + 1, aug(1), aug(31), CarAvailability.Kind.WITHDRAWN);
        givenNotCurrent(withdrawn);

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarAvailabilityNotFoundException.class,
                () -> carAvailabilityService.getStoredForCar(CAR_ID, 1L));
    }

    private void givenNotCurrent(final CarAvailability row) {
        Mockito.when(carAvailabilityDao.findCurrentById(CAR_ID, 1L)).thenReturn(Optional.empty());
        Mockito.when(carAvailabilityDao.findById(1L)).thenReturn(Optional.of(row));
    }
}
