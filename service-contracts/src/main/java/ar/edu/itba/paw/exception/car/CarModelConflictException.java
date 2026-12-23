package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/**
 * Raised when {@code POST /brands/{id}/models} attempts to create a model whose name already exists
 * for that brand.
 */
public final class CarModelConflictException extends RydenException {

    public CarModelConflictException() {
        super(MessageKeys.CATALOG_MODEL_ALREADY_EXISTS);
    }

    private CarModelConflictException(final Throwable cause) {
        super(cause, MessageKeys.CATALOG_MODEL_ALREADY_EXISTS);
    }

    public static CarModelConflictException wrapping(final Throwable cause) {
        return new CarModelConflictException(cause);
    }
}
