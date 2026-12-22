package ar.edu.itba.paw.services.car;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.persistence.car.CarDao;

@ExtendWith(MockitoExtension.class)
public class CarExhaustionServiceImplTest {

    @Mock
    private CarDao carDao;

    @Mock
    private CarAvailabilityService carAvailabilityService;

    @Mock
    private CarExhaustionRowProcessor carExhaustionRowProcessor;

    @InjectMocks
    private CarExhaustionServiceImpl carExhaustionService;

    @Test
    public void testRefreshExhaustedCarsReachesTheNextCarWhenOneFails() {
        // 1.Arrange
        final Instant now = Instant.parse("2026-05-01T12:00:00Z");
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.ACTIVE, null, 200)).thenReturn(List.of(1L, 2L));
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.UNAVAILABLE, null, 200)).thenReturn(List.of());
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(1L, 2L), now))
                .thenReturn(Map.of(1L, false, 2L, false));
        Mockito.when(carExhaustionRowProcessor.markUnavailableIfExhausted(1L, now))
                .thenThrow(new IllegalStateException("lock timeout"));
        Mockito.when(carExhaustionRowProcessor.markUnavailableIfExhausted(2L, now)).thenReturn(true);

        // 2.Act
        final int changed = carExhaustionService.refreshExhaustedCars(now);

        // 3.Assert
        Assertions.assertEquals(1, changed);
    }

    @Test
    public void testRefreshExhaustedCarsReachesTheNextBatchAndTheUnavailableCarsWhenABatchCannotBeRead() {
        // 1.Arrange
        final Instant now = Instant.parse("2026-05-01T12:00:00Z");
        final List<Long> unreadable = LongStream.rangeClosed(1, 200).boxed().toList();
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.ACTIVE, null, 200)).thenReturn(unreadable);
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.ACTIVE, 200L, 200)).thenReturn(List.of(201L));
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.UNAVAILABLE, null, 200)).thenReturn(List.of(300L));
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(unreadable, now))
                .thenThrow(new IllegalStateException("query timeout"));
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(201L), now))
                .thenReturn(Map.of(201L, false));
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(300L), now))
                .thenReturn(Map.of(300L, true));
        Mockito.when(carExhaustionRowProcessor.markUnavailableIfExhausted(201L, now)).thenReturn(true);
        Mockito.when(carExhaustionRowProcessor.republishIfBookable(300L, now)).thenReturn(true);

        // 2.Act
        final int changed = carExhaustionService.refreshExhaustedCars(now);

        // 3.Assert
        Assertions.assertEquals(2, changed);
    }
}
