package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/** Only a pending catalog entry can be rejected: cars already rely on a validated one. */
public final class CatalogEntryValidatedException extends RydenException {

    private CatalogEntryValidatedException(final String messageCode) {
        super(messageCode);
    }

    public static CatalogEntryValidatedException brand() {
        return new CatalogEntryValidatedException(MessageKeys.CATALOG_BRAND_VALIDATED);
    }

    public static CatalogEntryValidatedException model() {
        return new CatalogEntryValidatedException(MessageKeys.CATALOG_MODEL_VALIDATED);
    }
}
