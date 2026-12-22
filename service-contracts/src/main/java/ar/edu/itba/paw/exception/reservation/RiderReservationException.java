package ar.edu.itba.paw.exception.reservation;

/**
 * A reservation request whose data is invalid (dates, handover times, price, review fields). The web layer
 * answers it with a 400; a missing target, a forbidden action or a state conflict have their own types.
 */
public final class RiderReservationException extends ReservationException {

    public RiderReservationException(final String messageCode, final Object... args) {
        super(messageCode, args);
    }

    private RiderReservationException(final Throwable cause, final String messageCode, final Object... args) {
        super(cause, messageCode, args);
    }

    public static RiderReservationException wrapping(
            final Throwable cause, final String messageCode, final Object... args) {
        return new RiderReservationException(cause, messageCode, args);
    }
}
