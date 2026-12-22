package ar.edu.itba.paw.exception.reservation;

/**
 * A reservation operation names a reservation, a car or a rider that does not exist (or no longer does).
 * The web layer answers it with a 404.
 */
public final class ReservationNotFoundException extends ReservationException {

    public ReservationNotFoundException(final String messageCode, final Object... args) {
        super(messageCode, args);
    }
}
