package ar.edu.itba.paw.services.car;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.persistence.car.CarDao;

/**
 * Per-row {@code REQUIRES_NEW} helper for the exhaustion sweep. Extracted so the Spring proxy
 * honours a new transaction per car (self-invocation on {@link CarServiceImpl} would not).
 */
@Component
public class CarExhaustionRowProcessor {

    private final CarDao carDao;
    private final CarAvailabilityService carAvailabilityService;

    @Autowired
    public CarExhaustionRowProcessor(
            final CarDao carDao,
            @Lazy final CarAvailabilityService carAvailabilityService) {
        this.carDao = carDao;
        this.carAvailabilityService = carAvailabilityService;
    }

    /**
     * Pauses the car iff, under a write lock, it is still {@link Car.Status#ACTIVE} and still has no
     * bookable days (the owner may have published a new period after the sweep read it).
     *
     * @return {@code true} when the status flipped to {@link Car.Status#PAUSED}
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean pauseIfStillExhausted(final long carId) {
        carDao.lockForReservationWrite(carId);
        if (!carAvailabilityService.getBookableWallAvailabilityPeriodsByCars(List.of(carId))
                .getOrDefault(carId, List.of())
                .isEmpty()) {
            return false;
        }
        return carDao.updateCarStatusIfCurrent(carId, Car.Status.PAUSED, Car.Status.ACTIVE);
    }
}
