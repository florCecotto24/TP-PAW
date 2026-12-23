package ar.edu.itba.paw.services.car;


import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.util.CarAvailabilityAddressFormatter;

import ar.edu.itba.paw.services.reservation.ReservationService;
@ExtendWith(MockitoExtension.class)
public class CarAvailabilityCalendarServiceImplTest {

    @Mock
    private CarAvailabilityService carAvailabilityService;

    @Mock
    private ReservationService reservationService;

    @Mock
    private CarAvailabilityAddressFormatter carAvailabilityAddressFormatter;

    @InjectMocks
    private CarAvailabilityCalendarServiceImpl calendarService;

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

    private static CarAvailability buildAvailabilityWith(
            final long id, final long carId,
            final LocalDate start, final LocalDate end,
            final BigDecimal price, final LocalTime checkIn, final LocalTime checkOut,
            final String street) {
        return CarAvailability.builder()
                .id(id)
                .car(car(carId))
                .startInclusive(start)
                .endInclusive(end)
                .dayPrice(price)
                .startPointStreet(street)
                .checkInTime(checkIn)
                .checkOutTime(checkOut)
                .kind(CarAvailability.Kind.OFFERED)
                .build();
    }

    private static Instant farFutureInstant(final LocalDate baseDay) {
        return ZonedDateTime.of(baseDay.minusDays(10), LocalTime.of(0, 0), AppTimezone.WALL_ZONE).toInstant();
    }

    @Test
    public void testGetBookableSegmentsReturnsEmptyWhenNoAvailabilities() {
        // 1.Arrange
        Mockito.when(carAvailabilityService.findByCarId(CAR_ID)).thenReturn(List.of());
        Mockito.when(reservationService.findBlockingReservationsByCarId(CAR_ID)).thenReturn(List.of());

        // 2.Act
        final List<BookableSegmentProjection> result =
                calendarService.getBookableSegmentsForRiderDatePickerByCar(CAR_ID, null, null, Instant.now());

        // 3.Assert
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    public void testGetBookableSegmentsMergesContiguousDaysWithinSameAvailability() {
        // 1. Arrange
        final LocalDate start = LocalDate.of(2030, 9, 1);
        final LocalDate end = LocalDate.of(2030, 9, 6);
        final CarAvailability a = buildAvailabilityWith(
                20L, CAR_ID, start, end, PRICE, CHECK_IN, CHECK_OUT, "Av. Centro");
        Mockito.when(carAvailabilityService.findByCarId(CAR_ID)).thenReturn(List.of(a));
        Mockito.when(reservationService.findBlockingReservationsByCarId(CAR_ID)).thenReturn(List.of());
        Mockito.when(reservationService.getConfiguredPickupLeadHours()).thenReturn(24);
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(a)).thenReturn("Av. Centro");

        // 2. Act
        final List<BookableSegmentProjection> result =
                calendarService.getBookableSegmentsForRiderDatePickerByCar(CAR_ID, null, null, farFutureInstant(start));

        // 3. Assert
        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(start, result.get(0).getFrom());
        Assertions.assertEquals(end, result.get(0).getTo());
        Assertions.assertEquals(20L, result.get(0).getAvailabilityId());
    }

    @Test
    public void testGetBookableSegmentsKeepsSeparateWhenContiguousButDifferentAvailabilityId() {
        // 1.Arrange
        final LocalDate aStart = LocalDate.of(2030, 9, 1);
        final LocalDate aEnd = LocalDate.of(2030, 9, 3);
        final LocalDate bStart = LocalDate.of(2030, 9, 4);
        final LocalDate bEnd = LocalDate.of(2030, 9, 6);
        final CarAvailability a = buildAvailabilityWith(
                20L, CAR_ID, aStart, aEnd, PRICE, CHECK_IN, CHECK_OUT, "Av. Centro");
        final CarAvailability b = buildAvailabilityWith(
                21L, CAR_ID, bStart, bEnd, PRICE, CHECK_IN, CHECK_OUT, "Av. Centro");
        Mockito.when(carAvailabilityService.findByCarId(CAR_ID)).thenReturn(List.of(a, b));
        Mockito.when(reservationService.findBlockingReservationsByCarId(CAR_ID)).thenReturn(List.of());
        Mockito.when(reservationService.getConfiguredPickupLeadHours()).thenReturn(24);
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(a)).thenReturn("Av. Centro");
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(b)).thenReturn("Av. Centro");

        // 2.Act
        final List<BookableSegmentProjection> result =
                calendarService.getBookableSegmentsForRiderDatePickerByCar(CAR_ID, null, null, farFutureInstant(aStart));

        // 3.Assert
        Assertions.assertEquals(2, result.size());
        Assertions.assertEquals(20L, result.get(0).getAvailabilityId());
        Assertions.assertEquals(21L, result.get(1).getAvailabilityId());
    }

    @Test
    public void testGetBookableSegmentsKeepsSeparateWhenContiguousButDifferentPrice() {
        // 1.Arrange
        final LocalDate aStart = LocalDate.of(2030, 10, 1);
        final LocalDate aEnd = LocalDate.of(2030, 10, 3);
        final LocalDate bStart = LocalDate.of(2030, 10, 4);
        final LocalDate bEnd = LocalDate.of(2030, 10, 6);
        final BigDecimal priceB = new BigDecimal("200.00");
        final CarAvailability a = buildAvailabilityWith(
                30L, CAR_ID, aStart, aEnd, PRICE, CHECK_IN, CHECK_OUT, "Av. Centro");
        final CarAvailability b = buildAvailabilityWith(
                31L, CAR_ID, bStart, bEnd, priceB, CHECK_IN, CHECK_OUT, "Av. Centro");
        Mockito.when(carAvailabilityService.findByCarId(CAR_ID)).thenReturn(List.of(a, b));
        Mockito.when(reservationService.findBlockingReservationsByCarId(CAR_ID)).thenReturn(List.of());
        Mockito.when(reservationService.getConfiguredPickupLeadHours()).thenReturn(24);
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(a)).thenReturn("Av. Centro");
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(b)).thenReturn("Av. Centro");

        // 2.Act
        final List<BookableSegmentProjection> result =
                calendarService.getBookableSegmentsForRiderDatePickerByCar(CAR_ID, null, null, farFutureInstant(aStart));

        // 3.Assert
        Assertions.assertEquals(2, result.size());
        Assertions.assertEquals(aStart, result.get(0).getFrom());
        Assertions.assertEquals(aEnd, result.get(0).getTo());
        Assertions.assertEquals(PRICE, result.get(0).getDayPrice());
        Assertions.assertEquals(bStart, result.get(1).getFrom());
        Assertions.assertEquals(bEnd, result.get(1).getTo());
        Assertions.assertEquals(priceB, result.get(1).getDayPrice());
    }

    @Test
    public void testGetBookableSegmentsKeepsSeparateWhenContiguousButDifferentCheckInTime() {
        // 1.Arrange
        final LocalDate aStart = LocalDate.of(2030, 11, 1);
        final LocalDate aEnd = LocalDate.of(2030, 11, 3);
        final LocalDate bStart = LocalDate.of(2030, 11, 4);
        final LocalDate bEnd = LocalDate.of(2030, 11, 6);
        final CarAvailability a = buildAvailabilityWith(
                40L, CAR_ID, aStart, aEnd, PRICE, CHECK_IN, CHECK_OUT, "Av. Centro");
        final CarAvailability b = buildAvailabilityWith(
                41L, CAR_ID, bStart, bEnd, PRICE, LocalTime.of(8, 0), CHECK_OUT, "Av. Centro");
        Mockito.when(carAvailabilityService.findByCarId(CAR_ID)).thenReturn(List.of(a, b));
        Mockito.when(reservationService.findBlockingReservationsByCarId(CAR_ID)).thenReturn(List.of());
        Mockito.when(reservationService.getConfiguredPickupLeadHours()).thenReturn(24);
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(a)).thenReturn("Av. Centro");
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(b)).thenReturn("Av. Centro");

        // 2.Act
        final List<BookableSegmentProjection> result =
                calendarService.getBookableSegmentsForRiderDatePickerByCar(CAR_ID, null, null, farFutureInstant(aStart));

        // 3.Assert
        Assertions.assertEquals(2, result.size());
        Assertions.assertEquals(CHECK_IN, result.get(0).getCheckInTime());
        Assertions.assertEquals(LocalTime.of(8, 0), result.get(1).getCheckInTime());
    }

    private static CarAvailability layer(
            final long id, final LocalDate start, final LocalDate end,
            final CarAvailability.Kind kind, final OffsetDateTime createdAt) {
        return CarAvailability.builder()
                .id(id).car(car(CAR_ID)).startInclusive(start).endInclusive(end)
                .dayPrice(PRICE).startPointStreet("Av. Centro").checkInTime(CHECK_IN).checkOutTime(CHECK_OUT)
                .kind(kind).createdAt(createdAt)
                .build();
    }

    private static final OffsetDateTime OLDER = OffsetDateTime.of(2030, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC);

    @Test
    public void testOfferedSegmentsKeepOnlyTheOnesThatTouchTheRange() {
        // 1. Arrange — a withdrawn row splits the period into 1-9 and 21-30
        final CarAvailability period = layer(1L, LocalDate.of(2030, 9, 1), LocalDate.of(2030, 9, 30),
                CarAvailability.Kind.OFFERED, OLDER);
        final CarAvailability withdrawn = layer(2L, LocalDate.of(2030, 9, 10), LocalDate.of(2030, 9, 20),
                CarAvailability.Kind.WITHDRAWN, OLDER.plusDays(1));
        Mockito.when(carAvailabilityService.findByCarId(CAR_ID)).thenReturn(List.of(period, withdrawn));
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(period)).thenReturn("Av. Centro");

        // 2. Act
        final List<BookableSegmentProjection> result = calendarService.getOfferedSegmentsByCar(
                CAR_ID, LocalDate.of(2030, 9, 15), LocalDate.of(2030, 9, 25));

        // 3. Assert — the second stretch, whole
        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(LocalDate.of(2030, 9, 21), result.get(0).getFrom());
        Assertions.assertEquals(LocalDate.of(2030, 9, 30), result.get(0).getTo());
    }

    @Test
    public void testBookableSegmentsKeepOnlyTheOnesThatTouchTheRange() {
        // 1. Arrange
        final CarAvailability early = layer(1L, LocalDate.of(2030, 9, 1), LocalDate.of(2030, 9, 5),
                CarAvailability.Kind.OFFERED, OLDER);
        final CarAvailability late = layer(2L, LocalDate.of(2030, 9, 20), LocalDate.of(2030, 9, 25),
                CarAvailability.Kind.OFFERED, OLDER);
        Mockito.when(carAvailabilityService.findByCarId(CAR_ID)).thenReturn(List.of(early, late));
        Mockito.when(reservationService.findBlockingReservationsByCarId(CAR_ID)).thenReturn(List.of());
        Mockito.when(reservationService.getConfiguredPickupLeadHours()).thenReturn(24);
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(early)).thenReturn("Av. Centro");
        Mockito.when(carAvailabilityAddressFormatter.formatPublicPickupLocation(late)).thenReturn("Av. Centro");

        // 2. Act
        final List<BookableSegmentProjection> result = calendarService.getBookableSegmentsForRiderDatePickerByCar(
                CAR_ID, null, LocalDate.of(2030, 9, 19), OLDER.toInstant());

        // 3. Assert
        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals(1L, result.get(0).getAvailabilityId());
    }

    @Test
    public void testARangeThatEndsBeforeItStartsIsRejected() {
        // 1. Arrange
        final LocalDate from = LocalDate.of(2030, 9, 10);

        // 2. Act
        final CarValidationException ex = Assertions.assertThrows(CarValidationException.class,
                () -> calendarService.getOfferedSegmentsByCar(CAR_ID, from, from.minusDays(1)));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER, ex.getMessageCode());
    }

    @Test
    public void testACarWithAPendingModelHasNoBookableDays() {
        // 1. Arrange
        final CarAvailability period = layer(1L, LocalDate.of(2030, 9, 1), LocalDate.of(2030, 9, 30),
                CarAvailability.Kind.OFFERED, OLDER);
        period.getCar().setCarModel(CarModel.builder().name("Pending").validated(false).type(Car.Type.SEDAN)
                .brand(CarBrand.builder().name("Brand").validated(true).build()).build());
        Mockito.when(carAvailabilityService.findByCarIdsEndingOnOrAfter(List.of(CAR_ID), LocalDate.of(2030, 1, 1)))
                .thenReturn(List.of(period));
        Mockito.when(reservationService.findBlockingReservationsByCarIds(List.of(CAR_ID))).thenReturn(Map.of());

        // 2. Act
        final Map<Long, Boolean> bookable =
                calendarService.hasRiderBookableSegmentsByCarIds(List.of(CAR_ID), OLDER.toInstant());

        // 3. Assert
        Assertions.assertEquals(Map.of(CAR_ID, false), bookable);
    }

    @Test
    public void testACarWhoseDaysWereAllWithdrawnIsNotBookable() {
        // 1. Arrange
        final CarAvailability period = layer(1L, LocalDate.of(2030, 9, 1), LocalDate.of(2030, 9, 30),
                CarAvailability.Kind.OFFERED, OLDER);
        final CarAvailability withdrawn = layer(2L, LocalDate.of(2030, 9, 1), LocalDate.of(2030, 9, 30),
                CarAvailability.Kind.WITHDRAWN, OLDER.plusDays(1));
        Mockito.when(carAvailabilityService.findByCarIdsEndingOnOrAfter(List.of(CAR_ID), LocalDate.of(2030, 1, 1)))
                .thenReturn(List.of(period, withdrawn));
        Mockito.when(reservationService.findBlockingReservationsByCarIds(List.of(CAR_ID))).thenReturn(Map.of());

        // 2. Act
        final Map<Long, Boolean> bookable =
                calendarService.hasRiderBookableSegmentsByCarIds(List.of(CAR_ID), OLDER.toInstant());

        // 3. Assert
        Assertions.assertEquals(Map.of(CAR_ID, false), bookable);
    }
}
