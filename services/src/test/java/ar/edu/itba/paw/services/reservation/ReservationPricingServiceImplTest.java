package ar.edu.itba.paw.services.reservation;


import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.policy.MoneyFormatPolicy;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;

import ar.edu.itba.paw.services.car.CarAvailabilityService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.util.format.MoneyFormat;
/**
 * Pure date-math coverage for {@link ReservationPricingServiceImpl}; the per-day pricing
 * plan and validation paths are exercised end-to-end via the workflow controller and
 * integration tests.
 */
@ExtendWith(MockitoExtension.class)
class ReservationPricingServiceImplTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-01T15:00:00Z"), ZoneOffset.UTC);

    @Mock
    private CarAvailabilityService carAvailabilityService;

    @Mock
    private ReservationTimingPolicy reservationTimingPolicy;

    @Mock
    private CarService carService;

    @Mock
    private ReservationService reservationService;

    private ReservationPricingServiceImpl pricingService;

    @BeforeEach
    void setUp() {
        pricingService = pricingAt(CLOCK.instant());
    }

    private ReservationPricingServiceImpl pricingAt(final Instant now) {
        return new ReservationPricingServiceImpl(
                carAvailabilityService, reservationTimingPolicy,
                new MoneyFormat(MoneyFormatPolicy.fromValidatedConfiguration("ARS", "es-AR", 2, 2)),
                carService, reservationService, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    void testCalculateBillableDaysWhenWallDatesSpanSixteenDaysReturnsSixteen() {
        // 1.Arrange
        final OffsetDateTime startDate = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-04-15T10:00");
        final OffsetDateTime endDate = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-04-30T18:00");

        // 2.Act
        final long billableDays = pricingService.calculateBillableDays(startDate, endDate);

        // 3.Assert
        Assertions.assertEquals(16L, billableDays);
    }

    @Test
    void testCalculateBillableDaysWhenCrossingMidnightReturnsTwo() {
        // 1.Arrange
        final OffsetDateTime startDate = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-04-15T23:00");
        final OffsetDateTime endDate = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-04-16T01:00");

        // 2.Act
        final long billableDays = pricingService.calculateBillableDays(startDate, endDate);

        // 3.Assert
        Assertions.assertEquals(2L, billableDays);
    }

    @Test
    void testCalculateBillableDaysWhenEndNotAfterStartReturnsZero() {
        // 1.Arrange
        final OffsetDateTime startDate = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-04-15T10:00");
        final OffsetDateTime endDate = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-04-15T10:00");

        // 2.Act
        final long billableDays = pricingService.calculateBillableDays(startDate, endDate);

        // 3.Assert
        Assertions.assertEquals(0L, billableDays);
    }

    @ParameterizedTest
    @CsvSource({ "1234, 1234", "' 1234.56 ', 1234.56" })
    void testNormalizeClientReservationTotalAcceptsAPlainAmount(final String input, final String expected) {
        // 2.Act
        final Optional<String> normalized = pricingService.normalizeClientReservationTotal(input);

        // 3.Assert
        Assertions.assertEquals(Optional.of(expected), normalized);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "12a", "   " })
    void testNormalizeClientReservationTotalRejectsWhatIsNotAnAmount(final String input) {
        // 2.Act
        final Optional<String> normalized = pricingService.normalizeClientReservationTotal(input);

        // 3.Assert
        Assertions.assertTrue(normalized.isEmpty());
    }

    @Test
    void testAPickupLaterTodayIsAcceptedAtHalfPastElevenInTheBusinessZone() {
        // 1. Arrange — 02:30 UTC on March 2 is still 23:30 on March 1 in Buenos Aires.
        final ReservationPricingServiceImpl lateAtNight = pricingAt(Instant.parse("2026-03-02T02:30:00Z"));
        final OffsetDateTime pickup = OffsetDateTime.parse("2026-03-01T23:45:00-03:00");

        // 2. Act / 3. Assert
        Assertions.assertDoesNotThrow(() -> lateAtNight.validateWallPickupDateNotBeforeToday(pickup));
    }

    @Test
    void testAPickupOnTheDayBeforeIsRejectedAtHalfPastElevenInTheBusinessZone() {
        // 1. Arrange
        final ReservationPricingServiceImpl lateAtNight = pricingAt(Instant.parse("2026-03-02T02:30:00Z"));
        final OffsetDateTime pickup = OffsetDateTime.parse("2026-02-28T23:45:00-03:00");

        // 2. Act
        final RiderReservationException thrown = Assertions.assertThrows(RiderReservationException.class,
                () -> lateAtNight.validateWallPickupDateNotBeforeToday(pickup));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.RESERVATION_RIDER_DATES_NOT_FROM_TODAY, thrown.getMessageCode());
    }

    @Test
    void testAPickupExactlyAtTheLeadTimeIsRejected() {
        // 1. Arrange
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);
        final OffsetDateTime pickup = OffsetDateTime.now(CLOCK).plusHours(24);

        // 2. Act
        final RiderReservationException thrown = Assertions.assertThrows(RiderReservationException.class,
                () -> pricingService.validatePickupAtLeastConfiguredLeadAhead(pickup));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.RESERVATION_RIDER_PICKUP_MIN_24H, thrown.getMessageCode());
    }

    @Test
    void testAPickupAMinuteAfterTheLeadTimeIsAccepted() {
        // 1. Arrange
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(24);
        final OffsetDateTime pickup = OffsetDateTime.now(CLOCK).plusHours(24).plusMinutes(1);

        // 2. Act / 3. Assert
        Assertions.assertDoesNotThrow(() -> pricingService.validatePickupAtLeastConfiguredLeadAhead(pickup));
    }

    @Test
    void testReservationIntervalFitsCarAvailabilityRejectsWithdrawnDayInsideOfferedRow() {
        // 1. Arrange — offered row spans the whole month, but one wall day is WITHDRAWN.
        final long carId = 1L;
        final long availabilityId = 99L;
        final Car car = Car.builder()
                .id(carId)
                .owner(User.identities(1L, "owner@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        final CarAvailability offered = CarAvailability.builder()
                .id(availabilityId)
                .car(car)
                .startInclusive(LocalDate.of(2026, 6, 1))
                .endInclusive(LocalDate.of(2026, 6, 30))
                .dayPrice(new BigDecimal("100.00"))
                .kind(CarAvailability.Kind.OFFERED)
                .build();
        final CarAvailability withdrawn = CarAvailability.builder()
                .id(100L)
                .car(car)
                .startInclusive(LocalDate.of(2026, 6, 10))
                .endInclusive(LocalDate.of(2026, 6, 10))
                .dayPrice(new BigDecimal("100.00"))
                .kind(CarAvailability.Kind.WITHDRAWN)
                .build();
        final OffsetDateTime start = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-06-08T10:00");
        final OffsetDateTime end = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-06-12T18:00");
        Mockito.when(carAvailabilityService.findById(availabilityId)).thenReturn(Optional.of(offered));
        // Newer rows first (createdAt DESC, id DESC): withdrawn on 10th wins that day.
        Mockito.when(carAvailabilityService.findOverlappingRangeByCar(
                        carId, LocalDate.of(2026, 6, 8), LocalDate.of(2026, 6, 12)))
                .thenReturn(List.of(withdrawn, offered));

        // 2. Act
        final boolean fits = pricingService.reservationIntervalFitsCarAvailability(
                carId, availabilityId, start, end);

        // 3. Assert
        Assertions.assertFalse(fits);
    }

    @Test
    void testADayIsPickedUpAtTheCheckInTimeInForce() {
        // 1. Arrange
        final LocalDate day = LocalDate.of(2026, 6, 10);
        Mockito.when(carAvailabilityService.findEffectiveForDayByCar(1L, day))
                .thenReturn(Optional.of(availabilityOf(day, CarAvailability.Kind.OFFERED)));

        // 2. Act
        final OffsetDateTime pickup = pricingService.pickupAt(1L, day);

        // 3. Assert
        Assertions.assertEquals(AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-06-10T11:00"), pickup);
    }

    @Test
    void testADayIsReturnedAtTheCheckOutTimeInForce() {
        // 1. Arrange
        final LocalDate day = LocalDate.of(2026, 6, 10);
        Mockito.when(carAvailabilityService.findEffectiveForDayByCar(1L, day))
                .thenReturn(Optional.of(availabilityOf(day, CarAvailability.Kind.OFFERED)));

        // 2. Act
        final OffsetDateTime dropOff = pricingService.returnAt(1L, day);

        // 3. Assert
        Assertions.assertEquals(AvailabilityPeriod.parseWallLocalDateTimeToUtc("2026-06-10T17:00"), dropOff);
    }

    @Test
    void testAWithdrawnDayHasNoPickupTime() {
        // 1. Arrange
        final LocalDate day = LocalDate.of(2026, 6, 10);
        Mockito.when(carAvailabilityService.findEffectiveForDayByCar(1L, day))
                .thenReturn(Optional.of(availabilityOf(day, CarAvailability.Kind.WITHDRAWN)));

        // 2. Act
        final RiderReservationException thrown = Assertions.assertThrows(
                RiderReservationException.class, () -> pricingService.pickupAt(1L, day));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.RESERVATION_RIDER_OUTSIDE_AVAILABILITY, thrown.getMessageCode());
    }

    private static CarAvailability availabilityOf(final LocalDate day, final CarAvailability.Kind kind) {
        final Car car = Car.builder()
                .id(1L)
                .owner(User.identities(1L, "owner@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .minimumRentalDays(1)
                .build();
        return CarAvailability.builder()
                .id(10L)
                .car(car)
                .startInclusive(day)
                .endInclusive(day)
                .dayPrice(new BigDecimal("100.00"))
                .kind(kind)
                .checkInTime(LocalTime.of(11, 0))
                .checkOutTime(LocalTime.of(17, 0))
                .build();
    }

    @Test
    void testReservationTotalDisplayByCarThrowsWhenIntervalOverlapsBlockingReservation() {
        // 1. Arrange
        final long carId = 1L;
        final User owner = User.identities(1L, "owner@test.com", "O", "O");
        final Car car = Car.builder()
                .id(carId)
                .owner(owner)
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .minimumRentalDays(1)
                .build();
        final CarAvailability offered = CarAvailability.builder()
                .id(10L)
                .car(car)
                .startInclusive(LocalDate.of(2099, 6, 1))
                .endInclusive(LocalDate.of(2099, 6, 30))
                .dayPrice(new BigDecimal("100.00"))
                .kind(CarAvailability.Kind.OFFERED)
                .checkInTime(java.time.LocalTime.of(10, 0))
                .checkOutTime(java.time.LocalTime.of(18, 0))
                .build();
        final OffsetDateTime start = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2099-06-08T10:00");
        final OffsetDateTime end = AvailabilityPeriod.parseWallLocalDateTimeToUtc("2099-06-12T18:00");
        Mockito.when(carService.getCarById(carId)).thenReturn(Optional.of(car));
        Mockito.when(reservationTimingPolicy.getPickupLeadHours()).thenReturn(1);
        Mockito.when(reservationTimingPolicy.getMaxBillableDaysPerReservation()).thenReturn(30);
        Mockito.when(carAvailabilityService.findOverlappingRangeByCar(
                        carId, LocalDate.of(2099, 6, 8), LocalDate.of(2099, 6, 12)))
                .thenReturn(List.of(offered));
        Mockito.when(carAvailabilityService.findEffectiveForDayByCar(carId, LocalDate.of(2099, 6, 8)))
                .thenReturn(Optional.of(offered));
        Mockito.when(carAvailabilityService.findEffectiveForDayByCar(carId, LocalDate.of(2099, 6, 12)))
                .thenReturn(Optional.of(offered));
        Mockito.when(reservationService.hasActiveOverlapByCar(carId, start, end)).thenReturn(true);

        // 2.Act / 3.Assert
        Assertions.assertThrows(
                ReservationConflictException.class,
                () -> pricingService.reservationTotalDisplayByCar(carId, "2099-06-08T10:00", "2099-06-12T18:00"));
    }
}
