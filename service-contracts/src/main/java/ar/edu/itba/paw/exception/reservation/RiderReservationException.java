package ar.edu.itba.paw.exception.reservation;

/**
 * A reservation request whose data is invalid (dates, handover times, price, review fields). The web layer
 * answers it with a 400, except for a review that is not allowed or was already submitted, which is a 409.
 * A missing target, a forbidden action or any other state conflict have their own types.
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
