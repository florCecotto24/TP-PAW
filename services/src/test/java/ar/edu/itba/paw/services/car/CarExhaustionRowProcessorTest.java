package ar.edu.itba.paw.services.car;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.persistence.car.CarDao;

@ExtendWith(MockitoExtension.class)
class CarExhaustionRowProcessorTest {

    private static final long CAR_ID = 1L;

    @Mock
    private CarDao carDao;

    @Mock
    private CarAvailabilityService carAvailabilityService;

    @InjectMocks
    private CarExhaustionRowProcessor rowProcessor;

    @Test
    void testPauseIfStillExhaustedPausesACarWithoutBookableDays() {
        // 1.Arrange
        Mockito.when(carAvailabilityService.getBookableWallAvailabilityPeriodsByCars(List.of(CAR_ID)))
                .thenReturn(Map.of());
        Mockito.when(carDao.updateCarStatusIfCurrent(CAR_ID, Car.Status.PAUSED, Car.Status.ACTIVE)).thenReturn(true);

        // 2.Act
        final boolean paused = rowProcessor.pauseIfStillExhausted(CAR_ID);

        // 3.Assert
        Assertions.assertTrue(paused);
    }

    @Test
    void testPauseIfStillExhaustedSkipsACarWithAPeriodPublishedMeanwhile() {
        // 1.Arrange: lenient, because the car is ACTIVE and only the new period must prevent the pause
        Mockito.when(carAvailabilityService.getBookableWallAvailabilityPeriodsByCars(List.of(CAR_ID)))
                .thenReturn(Map.of(CAR_ID, List.of(
                        AvailabilityPeriod.of(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 10)))));
        Mockito.lenient().when(carDao.updateCarStatusIfCurrent(CAR_ID, Car.Status.PAUSED, Car.Status.ACTIVE))
                .thenReturn(true);

        // 2.Act
        final boolean paused = rowProcessor.pauseIfStillExhausted(CAR_ID);

        // 3.Assert
        Assertions.assertFalse(paused);
    }

    @Test
    void testPauseIfStillExhaustedSkipsACarThatIsNoLongerActive() {
        // 1.Arrange
        Mockito.when(carAvailabilityService.getBookableWallAvailabilityPeriodsByCars(List.of(CAR_ID)))
                .thenReturn(Map.of());
        Mockito.when(carDao.updateCarStatusIfCurrent(CAR_ID, Car.Status.PAUSED, Car.Status.ACTIVE)).thenReturn(false);

        // 2.Act
        final boolean paused = rowProcessor.pauseIfStillExhausted(CAR_ID);

        // 3.Assert
        Assertions.assertFalse(paused);
    }
}
