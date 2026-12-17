package ar.edu.itba.paw.webapp.support;

import java.util.Locale;

import ar.edu.itba.paw.models.util.search.MyHubSortSanitizer;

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
            default -> MyHubSortSanitizer.sanitize(restSort, DEFAULT_SORT);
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

    public static boolean isBrowseShortcut(final String restSort) {
        if (restSort == null || restSort.isBlank()) {
            return false;
        }
        final String normalized = restSort.trim().toLowerCase(Locale.ROOT);
        return "price_asc".equals(normalized) || "recent".equals(normalized);
    }
}
