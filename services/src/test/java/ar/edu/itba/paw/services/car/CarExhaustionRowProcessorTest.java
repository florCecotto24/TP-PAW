package ar.edu.itba.paw.services.car;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.persistence.car.CarDao;
import ar.edu.itba.paw.services.reservation.ReservationService;

@ExtendWith(MockitoExtension.class)
class CarExhaustionRowProcessorTest {

    private static final long CAR_ID = 1L;
    private static final Instant NOW = Instant.parse("2026-05-01T12:00:00Z");

    @Mock
    private CarDao carDao;

    @Mock
    private CarAvailabilityService carAvailabilityService;

    @Mock
    private CarService carService;

    @Mock
    private CarListingPolicyService carListingPolicyService;

    @Mock
    private ReservationService reservationService;

    @InjectMocks
    private CarExhaustionRowProcessor rowProcessor;

    @Test
    void testMarkUnavailableIfExhaustedTakesACarWithoutBookableDays() {
        // 1.Arrange
        givenActiveCar(false, Reservation.Status.ACCEPTED);

        // 2.Act
        final boolean marked = rowProcessor.markUnavailableIfExhausted(CAR_ID, NOW);

        // 3.Assert
        Assertions.assertTrue(marked);
    }

    @Test
    void testMarkUnavailableIfExhaustedSkipsACarWithAPeriodPublishedMeanwhile() {
        // 1.Arrange
        givenActiveCar(true, Reservation.Status.ACCEPTED);

        // 2.Act
        final boolean marked = rowProcessor.markUnavailableIfExhausted(CAR_ID, NOW);

        // 3.Assert
        Assertions.assertFalse(marked);
    }

    @Test
    void testMarkUnavailableIfExhaustedSkipsACarWithAReservationToPay() {
        // 1.Arrange
        givenActiveCar(false, Reservation.Status.PENDING);

        // 2.Act
        final boolean marked = rowProcessor.markUnavailableIfExhausted(CAR_ID, NOW);

        // 3.Assert
        Assertions.assertFalse(marked);
    }

    /** Lenient: only the condition each test names must decide. */
    private void givenActiveCar(final boolean bookable, final Reservation.Status reservationStatus) {
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(CAR_ID), NOW))
                .thenReturn(Map.of(CAR_ID, bookable));
        Mockito.lenient().when(reservationService.findBlockingReservationsByCarId(CAR_ID)).thenReturn(List.of(
                new BlockingReservationProjection(90L, CAR_ID, OffsetDateTime.parse("2026-05-10T10:00:00Z"),
                        OffsetDateTime.parse("2026-05-12T10:00:00Z"), reservationStatus)));
        Mockito.lenient().when(carDao.updateCarStatusIfCurrent(CAR_ID, Car.Status.UNAVAILABLE, Car.Status.ACTIVE))
                .thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({", ACTIVE", "INSURANCE, LACK_DOC"})
    void testRepublishIfBookableDependsOnTheDocumentsOfTheCar(
            final CarActivationRequirement missing, final Car.Status expected) {
        // 1.Arrange: strict stubs fail the test if the car goes to any other status
        final Car car = car(Car.Status.UNAVAILABLE);
        Mockito.when(carDao.getCarById(CAR_ID)).thenReturn(Optional.of(car));
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(CAR_ID), NOW))
                .thenReturn(Map.of(CAR_ID, true));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.ofNullable(missing));
        Mockito.when(carDao.updateCarStatusIfCurrent(CAR_ID, expected, Car.Status.UNAVAILABLE)).thenReturn(true);

        // 2.Act
        final boolean republished = rowProcessor.republishIfBookable(CAR_ID, NOW);

        // 3.Assert
        Assertions.assertTrue(republished);
    }

    @Test
    void testRepublishIfBookableSkipsACarStillWithoutBookableDays() {
        // 1.Arrange
        Mockito.when(carDao.getCarById(CAR_ID)).thenReturn(Optional.of(car(Car.Status.UNAVAILABLE)));
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(CAR_ID), NOW))
                .thenReturn(Map.of(CAR_ID, false));

        // 2.Act
        final boolean republished = rowProcessor.republishIfBookable(CAR_ID, NOW);

        // 3.Assert
        Assertions.assertFalse(republished);
    }

    @ParameterizedTest
    @EnumSource(value = Car.Status.class, mode = EnumSource.Mode.EXCLUDE, names = "UNAVAILABLE")
    void testRepublishIfBookableLeavesACarInAnyOtherStatus(final Car.Status status) {
        // 1.Arrange: lenient, because the car has bookable days and only its status must keep it
        Mockito.when(carDao.getCarById(CAR_ID)).thenReturn(Optional.of(car(status)));
        Mockito.lenient().when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(CAR_ID), NOW))
                .thenReturn(Map.of(CAR_ID, true));
        Mockito.lenient().when(carDao.updateCarStatusIfCurrent(CAR_ID, Car.Status.ACTIVE, Car.Status.UNAVAILABLE))
                .thenReturn(true);

        // 2.Act
        final boolean republished = rowProcessor.republishIfBookable(CAR_ID, NOW);

        // 3.Assert
        Assertions.assertFalse(republished);
    }

    private static Car car(final Car.Status status) {
        return Car.builder()
                .id(CAR_ID)
                .owner(User.identities(2L, "owner@test.com", "Owner", "Test"))
                .plate("EXH001")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(status)
                .build();
    }
}
