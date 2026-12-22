package ar.edu.itba.paw.models.dto.car;

import java.math.BigDecimal;
import java.util.Optional;

/** Resolved market badge data for one consumer browse card. */
public final class ConsumerCarCardMarketContext {

    private final PriceMarketPosition position;
    private final CarPriceMarketInsight insight;

    private ConsumerCarCardMarketContext(
            final PriceMarketPosition position,
            final CarPriceMarketInsight insight) {
        this.position = position;
        this.insight = insight;
    }

    public static Optional<ConsumerCarCardMarketContext> fromInsight(
            final CarPriceMarketInsight insight,
            final BigDecimal dayPrice) {
        return insight.classifyDayPrice(dayPrice)
                .map(position -> new ConsumerCarCardMarketContext(position, insight));
    }

    public PriceMarketPosition getPosition() {
        return position;
    }

    public CarPriceMarketInsight getInsight() {
        return insight;
    }
}
