package ar.edu.itba.paw.webapp.support;

import java.util.Locale;
import java.util.Map;

import ar.edu.itba.paw.models.util.search.SortOrder;

/** Maps the REST {@code sort} query tokens of the reservation list to a {@link SortOrder}. */
public final class RestReservationSortMapper {

    private static final Map<String, SortOrder> ORDERS_BY_TOKEN = Map.of(
            "recent", SortOrder.NEWEST,
            "oldest", SortOrder.OLDEST,
            "price_asc", SortOrder.PRICE_ASC,
            "price_desc", SortOrder.PRICE_DESC);

    private RestReservationSortMapper() {
    }

    /** The order of a documented token, or the newest first for an absent sort. */
    public static SortOrder toSortOrder(final String restSort) {
        return isAbsent(restSort) ? SortOrder.NEWEST : ORDERS_BY_TOKEN.get(normalize(restSort));
    }

    /** {@code true} for an absent sort or one of the documented REST tokens. */
    public static boolean isKnown(final String restSort) {
        return isAbsent(restSort) || ORDERS_BY_TOKEN.containsKey(normalize(restSort));
    }

    private static boolean isAbsent(final String restSort) {
        return restSort == null || restSort.isBlank();
    }

    private static String normalize(final String restSort) {
        return restSort.trim().toLowerCase(Locale.ROOT);
    }
}
