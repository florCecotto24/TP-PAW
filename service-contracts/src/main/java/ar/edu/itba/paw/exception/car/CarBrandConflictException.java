package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/**
 * Raised when {@code POST /brands} attempts to create a brand whose name already exists.
 */
public final class CarBrandConflictException extends RydenException {

    public CarBrandConflictException() {
        super(MessageKeys.CATALOG_BRAND_ALREADY_EXISTS);
    }

    private CarBrandConflictException(final Throwable cause) {
        super(cause, MessageKeys.CATALOG_BRAND_ALREADY_EXISTS);
    }

    public static CarBrandConflictException wrapping(final Throwable cause) {
        return new CarBrandConflictException(cause);
    }
}
