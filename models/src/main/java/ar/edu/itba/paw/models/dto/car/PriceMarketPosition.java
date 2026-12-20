package ar.edu.itba.paw.models.dto.car;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

/** Consumer browse card price positioning relative to same brand/model market average. */
public enum PriceMarketPosition {
    BELOW_MARKET,
    AT_MARKET,
    ABOVE_MARKET;

    /**
     * The bands a search keeps (OR), without repeats. Asking for every band is the same as not filtering, so
     * it is an empty list.
     */
    public static List<PriceMarketPosition> asFilter(final Collection<PriceMarketPosition> bands) {
        if (bands == null || bands.isEmpty()) {
            return List.of();
        }
        final LinkedHashSet<PriceMarketPosition> distinct = new LinkedHashSet<>(bands);
        distinct.remove(null);
        return distinct.size() == values().length ? List.of() : List.copyOf(distinct);
    }
}
