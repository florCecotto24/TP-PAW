package ar.edu.itba.paw.webapp.support;

import java.util.Locale;

import javax.ws.rs.BadRequestException;

import ar.edu.itba.paw.exception.MessageKeys;

/** Maps REST {@code sort} query tokens to internal {@code field,direction} keys. */
public final class RestCarSortMapper {

    private static final String DEFAULT_SORT = "date,desc";

    private RestCarSortMapper() {
    }

    public static String toInternalSort(final String restSort) {
        if (restSort == null || restSort.isBlank()) {
            return DEFAULT_SORT;
        }
        return switch (restSort.trim().toLowerCase(Locale.ROOT)) {
            case "price_asc" -> "price,asc";
            case "price_desc" -> "price,desc";
            case "rating_desc" -> "rating,desc";
            case "recent" -> "date,desc";
            case "name" -> "name,asc";
            default -> throw new BadRequestException(MessageKeys.ERROR_UNKNOWN_SORT);
        };
    }

    /** {@code true} for an absent sort or one of the documented REST tokens. */
    public static boolean isKnown(final String restSort) {
        if (restSort == null || restSort.isBlank()) {
            return true;
        }
        return switch (restSort.trim().toLowerCase(Locale.ROOT)) {
            case "price_asc", "price_desc", "rating_desc", "recent", "name" -> true;
            default -> false;
        };
    }
}
