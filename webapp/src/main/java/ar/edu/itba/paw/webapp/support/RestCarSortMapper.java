package ar.edu.itba.paw.webapp.support;

import java.util.Locale;
import java.util.Map;

import javax.ws.rs.BadRequestException;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.util.search.SortOrder;

/** Maps the REST {@code sort} query tokens of the car lists to a {@link SortOrder}. */
public final class RestCarSortMapper {

    private static final Map<String, SortOrder> ORDERS_BY_TOKEN = Map.of(
            "price_asc", SortOrder.PRICE_ASC,
            "price_desc", SortOrder.PRICE_DESC,
            "rating_desc", SortOrder.RATING_DESC,
            "recent", SortOrder.NEWEST,
            "name", SortOrder.NAME_ASC);

    private RestCarSortMapper() {
    }

    public static SortOrder toSortOrder(final String restSort) {
        if (restSort == null || restSort.isBlank()) {
            return SortOrder.NEWEST;
        }
        final SortOrder order = ORDERS_BY_TOKEN.get(normalize(restSort));
        if (order == null) {
            throw new BadRequestException(MessageKeys.ERROR_UNKNOWN_SORT);
        }
        return order;
    }

    /** {@code true} for an absent sort or one of the documented REST tokens. */
    public static boolean isKnown(final String restSort) {
        return restSort == null || restSort.isBlank() || ORDERS_BY_TOKEN.containsKey(normalize(restSort));
    }

    private static String normalize(final String restSort) {
        return restSort.trim().toLowerCase(Locale.ROOT);
    }
}
