package ar.edu.itba.paw.exception.user;

public final class EmailAlreadyExistsException extends UserException {

    public EmailAlreadyExistsException(final String messageCode, final Object... args) {
        super(messageCode, args);
    }

    public EmailAlreadyExistsException(final Throwable cause, final String messageCode, final Object... args) {
        super(cause, messageCode, args);
    }
}
