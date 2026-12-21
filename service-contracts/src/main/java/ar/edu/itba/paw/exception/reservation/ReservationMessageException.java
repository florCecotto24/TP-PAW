package ar.edu.itba.paw.exception.reservation;

/**
 * A chat message whose content is invalid (empty, too long, an attachment of a wrong type or size). The web
 * layer answers it with a 400; a caller outside the chat or a closed chat have their own types.
 */
public final class ReservationMessageException extends ReservationException {

    public ReservationMessageException(final String messageCode, final Object... args) {
        super(messageCode, args);
    }
}
