package ar.edu.itba.paw.services.car;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.persistence.car.CarDao;

@Service
public class CarExhaustionServiceImpl implements CarExhaustionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(CarExhaustionServiceImpl.class);

    private static final int BATCH_SIZE = 200;

    private final CarDao carDao;
    private final CarAvailabilityService carAvailabilityService;
    private final CarExhaustionRowProcessor carExhaustionRowProcessor;

    @Autowired
    public CarExhaustionServiceImpl(
            final CarDao carDao,
            final CarAvailabilityService carAvailabilityService,
            final CarExhaustionRowProcessor carExhaustionRowProcessor) {
        this.carDao = carDao;
        this.carAvailabilityService = carAvailabilityService;
        this.carExhaustionRowProcessor = carExhaustionRowProcessor;
    }

    /**
     * Deliberately NOT {@code @Transactional}: each change commits on its own in {@link CarExhaustionRowProcessor};
     * an outer TX would hold the connection for the whole catalog scan and roll back every change on a single
     * failure.
     */
    @Override
    public int refreshExhaustedCars(final Instant now) {
        final int exhausted = sweepCars(Car.Status.ACTIVE, now, (carId, bookable) ->
                !bookable && carExhaustionRowProcessor.markUnavailableIfExhausted(carId, now));
        final int republished = sweepCars(Car.Status.UNAVAILABLE, now, (carId, bookable) ->
                bookable && carExhaustionRowProcessor.republishIfBookable(carId, now));
        LOGGER.atInfo()
                .addArgument(exhausted)
                .addArgument(republished)
                .log("Car exhaustion sweep: {} active cars ran out of bookable days, {} unavailable cars got some back");
        return exhausted + republished;
    }

    @FunctionalInterface
    private interface CarSweepStep {
        boolean apply(long carId, boolean bookable);
    }

    private int sweepCars(final Car.Status status, final Instant now, final CarSweepStep step) {
        Long afterId = null;
        int changed = 0;
        while (true) {
            final List<Long> carIds = carDao.findCarIdsByStatusAfter(status, afterId, BATCH_SIZE);
            if (carIds.isEmpty()) {
                return changed;
            }
            afterId = carIds.get(carIds.size() - 1);
            changed += sweepBatch(carIds, status, now, step);
            if (carIds.size() < BATCH_SIZE) {
                return changed;
            }
        }
    }

    private int sweepBatch(
            final List<Long> carIds, final Car.Status status, final Instant now, final CarSweepStep step) {
        final Map<Long, Boolean> bookableByCarId;
        try {
            // One batch per page: two queries in all, not two per car.
            bookableByCarId = carAvailabilityService.hasRiderBookableSegmentsByCarIds(carIds, now);
        } catch (final RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(carIds.size()).addArgument(status).addArgument(carIds.get(0))
                    .log("Failed to read the bookable days of a batch of {} cars in status {} from id={} on");
            return 0;
        }
        int changed = 0;
        for (final Long carId : carIds) {
            try {
                if (step.apply(carId, bookableByCarId.getOrDefault(carId, false))) {
                    changed++;
                }
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(carId).addArgument(status)
                        .log("Failed to sweep the car id={} in status {}");
            }
        }
        return changed;
    }
}
