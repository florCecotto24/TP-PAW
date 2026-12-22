package ar.edu.itba.paw.services.car;

import java.time.Instant;

import ar.edu.itba.paw.models.domain.car.Car;

/** Daily sweep of the cars that run out of bookable days, or get some back. */
public interface CarExhaustionService {

    /**
     * Moves every {@link Car.Status#ACTIVE} car without a bookable day from {@code now} on to
     * {@link Car.Status#UNAVAILABLE}, unless a reservation of it waits for its payment, and applies
     * {@link CarService#republishIfBookable} to every unavailable one. The owner's {@link Car.Status#PAUSED} cars are left alone.
     * A car or a batch that fails is logged and skipped.
     *
     * @return how many cars changed status
     */
    int refreshExhaustedCars(Instant now);
}
