package ar.edu.itba.paw.exception.reservation;

/**
 * A reservation operation that the current state of the reservation, its car or its participants does not
 * allow (not pending any more, a deadline passed, a receipt already stored, the chat closed, ...). The web
 * layer answers it with a 409.
 */
public final class ReservationConflictException extends ReservationException {

    public ReservationConflictException(final String messageCode, final Object... args) {
        super(messageCode, args);
    }
}
