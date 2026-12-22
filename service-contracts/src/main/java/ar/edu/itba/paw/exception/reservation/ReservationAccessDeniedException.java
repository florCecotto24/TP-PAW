package ar.edu.itba.paw.exception.reservation;


import ar.edu.itba.paw.exception.MessageKeys;

/**
 * The caller may not do this with the reservation: it is not a participant in the role it acts as, it or the
 * other party is blocked, it would reserve its own car, or it lacks the documents to reserve. The web layer
 * answers it with a 403, which does not tell whether a reservation the caller cannot see exists.
 */
public final class ReservationAccessDeniedException extends ReservationException {

    private ReservationAccessDeniedException(final String messageCode, final Object... args) {
        super(messageCode, args);
    }

    public static ReservationAccessDeniedException denied() {
        return new ReservationAccessDeniedException(MessageKeys.RESERVATION_CANCEL_NOT_ALLOWED);
    }

    public static ReservationAccessDeniedException withCode(final String messageCode, final Object... args) {
        return new ReservationAccessDeniedException(messageCode, args);
    }
}
