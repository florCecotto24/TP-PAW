package ar.edu.itba.paw.models.dto.car;

import java.util.List;
import java.util.Map;

import ar.edu.itba.paw.models.dto.Page;

/** A car card and its place in the market, {@code null} without enough comparable cars. */
public record CarCardWithMarket(CarCard card, ConsumerCarCardMarketContext marketContext) {

    /** The same page of cards, each with its context from {@code contexts}, by car id. */
    public static Page<CarCardWithMarket> page(
            final Page<CarCard> cards, final Map<Long, ConsumerCarCardMarketContext> contexts) {
        final List<CarCardWithMarket> content = cards.getContent().stream()
                .map(card -> new CarCardWithMarket(card, contexts.get(card.getCarId())))
                .toList();
        return cards.withContent(content);
    }
}
