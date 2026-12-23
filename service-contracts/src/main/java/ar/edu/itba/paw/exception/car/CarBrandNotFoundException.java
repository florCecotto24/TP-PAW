package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/**
 * Raised when an operation names a brand id that does not exist, or one the caller may not see yet.
 */
public final class CarBrandNotFoundException extends RydenException {

    private final long brandId;

    public CarBrandNotFoundException(final long brandId) {
        super(MessageKeys.CATALOG_BRAND_NOT_FOUND);
        this.brandId = brandId;
    }

    public long getBrandId() {
        return brandId;
    }
}
