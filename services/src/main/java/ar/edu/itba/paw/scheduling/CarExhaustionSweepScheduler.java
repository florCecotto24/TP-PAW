package ar.edu.itba.paw.scheduling;

import java.time.Clock;

import ar.edu.itba.paw.services.car.CarExhaustionService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.util.time.AppTimezone;

/**
 * Moves the {@code ACTIVE} cars without a bookable wall day left to {@code UNAVAILABLE}, so the public catalogue
 * stops surfacing them when time advances without owner action, and republishes the ones that got days back.
 * Cron and zone are read from configuration ({@code app.scheduler.listing-exhaustion.*}); the defaults coincide with
 * {@link AppTimezone#WALL_ZONE}.
 */
@Component
public final class CarExhaustionSweepScheduler {

    private final CarExhaustionService carExhaustionService;
    private final Clock clock;

    @Autowired
    public CarExhaustionSweepScheduler(final CarExhaustionService carExhaustionService, final Clock clock) {
        this.carExhaustionService = carExhaustionService;
        this.clock = clock;
    }

    @Scheduled(
            cron = "${app.scheduler.listing-exhaustion.cron:0 0 4 * * ?}",
            zone = "${app.scheduler.listing-exhaustion.zone:${app.scheduler.default-zone}}")
    public void sweepExhaustedListings() {
        carExhaustionService.refreshExhaustedCars(clock.instant());
    }
}
