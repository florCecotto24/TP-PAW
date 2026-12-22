package ar.edu.itba.paw.scheduling;

import ar.edu.itba.paw.services.reservation.ReservationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Finishes the {@code started} reservations whose owner never marked the return, a grace period after the
 * planned return (cron from {@code app.scheduler.reservation-finish.cron}).
 */
@Component
public final class ReservationFinishTransitionScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReservationFinishTransitionScheduler.class);

    private final ReservationService reservationService;

    @Autowired
    public ReservationFinishTransitionScheduler(final ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    @Scheduled(
            cron = "${app.scheduler.reservation-finish.cron:0 20 * * * ?}",
            zone = "${app.scheduler.reservation-finish.zone:${app.scheduler.default-zone}}")
    public void finishOverdueStartedReservations() {
        try {
            reservationService.finishOverdueStartedReservations();
        } catch (final RuntimeException e) {
            LOGGER.atError().setCause(e).log("Reservation finish transition failed");
        }
    }
}
