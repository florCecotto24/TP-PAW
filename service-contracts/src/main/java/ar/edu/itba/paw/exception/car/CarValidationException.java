package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.RydenException;

public class CarValidationException extends RydenException {

    public CarValidationException(final String messageCode, final Object... args) {
        super(messageCode, args);
    }

    protected CarValidationException(final Throwable cause, final String messageCode, final Object... args) {
        super(cause, messageCode, args);
    }

    public static CarValidationException wrapping(
            final Throwable cause, final String messageCode, final Object... args) {
        return new CarValidationException(cause, messageCode, args);
    }
}
