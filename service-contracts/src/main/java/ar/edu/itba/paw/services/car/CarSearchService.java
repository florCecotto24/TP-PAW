package ar.edu.itba.paw.services.car;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;

/** Public browse and search of the catalog, and the market figures of its prices. */
public interface CarSearchService {

    /**
     * Public browse ({@code GET /cars} with no owner, favorites or similar-car filter). Without any filter and
     * sorted by lowest price ({@code price,asc}) or newest ({@code date,desc}), it uses the cheapest / most
     * recent queries, which have no filters; otherwise the full search.
     */
    Page<CarCardWithMarket> browseCarCards(CarSearchRequest request);

    /**
     * Page of the cars of the same type as {@code carId}, without it, best rated first. Same rule as the public
     * browse: active cars with some day still offered. Empty when {@code carId} has no model, and so no type.
     */
    Page<CarCardWithMarket> findSimilarCarCards(long carId, int page, int pageSize);

    /**
     * Market figures of the day prices of a brand and model.
     */
    Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            String brand, String model, Long excludeCarId);

    /**
     * Market figures for each of the cars, from the other cars of its brand and model, by car id.
     */
    Map<Long, CarPriceMarketInsight> findActiveDayPriceMarketInsightsByCarIds(Collection<Long> carIds);
}
