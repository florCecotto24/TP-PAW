package ar.edu.itba.paw.services.car;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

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
    private final CarService carService;
    private final CarListingPolicyService carListingPolicyService;

    @Autowired
    public CarExhaustionRowProcessor(
            final CarDao carDao,
            @Lazy final CarAvailabilityService carAvailabilityService,
            @Lazy final CarService carService,
            final CarListingPolicyService carListingPolicyService) {
        this.carDao = carDao;
        this.carAvailabilityService = carAvailabilityService;
        this.carService = carService;
        this.carListingPolicyService = carListingPolicyService;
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

    /**
     * Takes the car out of {@link Car.Status#UNAVAILABLE} iff, under its lock, it has a bookable day: to
     * {@link Car.Status#ACTIVE}, or to {@link Car.Status#LACK_DOC} when it misses a requirement.
     *
     * @return {@code true} when the status changed
     */
    @Transactional
    public boolean republishIfBookable(final long carId, final Instant now) {
        carService.lockForStatusWrite(carId);
        final Optional<Car> unavailable = carDao.getCarById(carId)
                .filter(car -> car.getStatus() == Car.Status.UNAVAILABLE);
        if (unavailable.isEmpty() || !hasBookableDay(carId, now)) {
            return false;
        }
        final Car car = unavailable.get();
        final Car.Status next =
                carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()).isEmpty()
                        ? Car.Status.ACTIVE
                        : Car.Status.LACK_DOC;
        return carDao.updateCarStatusIfCurrent(carId, next, Car.Status.UNAVAILABLE);
    }

    private boolean hasBookableDay(final long carId, final Instant now) {
        return carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(carId), now)
                .getOrDefault(carId, false);
    }
}
