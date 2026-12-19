package ar.edu.itba.paw.webapp.exception;

import ar.edu.itba.paw.exception.RydenException;

/** An uploaded file, a part of a multipart body or the whole body is over the limit of its endpoint. */
public final class PayloadTooLargeException extends RydenException {

    public PayloadTooLargeException(final String messageCode, final Object... args) {
        super(messageCode, args);
    }
}
