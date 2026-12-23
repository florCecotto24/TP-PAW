package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/**
 * Raised when an operation names a model id that does not exist, or one the caller may not see yet.
 */
public final class CarModelNotFoundException extends RydenException {

    private final long modelId;

    public CarModelNotFoundException(final long modelId) {
        super(MessageKeys.CATALOG_MODEL_NOT_FOUND);
        this.modelId = modelId;
    }

    private CarModelNotFoundException(final long modelId, final Throwable cause) {
        super(cause, MessageKeys.CATALOG_MODEL_NOT_FOUND);
        this.modelId = modelId;
    }

    public static CarModelNotFoundException wrapping(final long modelId, final Throwable cause) {
        return new CarModelNotFoundException(modelId, cause);
    }

    public long getModelId() {
        return modelId;
    }
}
