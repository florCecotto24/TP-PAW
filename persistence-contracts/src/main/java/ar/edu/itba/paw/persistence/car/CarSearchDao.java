package ar.edu.itba.paw.persistence.car;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;

/**
 * Public car browse: the search with filters, the cheapest and newest shortcuts, similar cars, and the market
 * prices of a model. Only cars that are active, have some day still offered and whose owner is not blocked.
 * {@code browseWallDate} is the first day that can be booked; null means today.
 */
public interface CarSearchDao {

    /**
     * Public browse: page of the cars of the same type as {@code carId}, without it, best rated first. Empty when
     * {@code carId} has no model, and so no type.
     */
    Page<CarCard> findSimilarCarCards(long carId, int page, int pageSize, LocalDate browseWallDate);

    /**
     * Public browse: page of cheapest cars. Pagination (offset/limit) and total count are computed
     * inside the DAO so callers do not have to compose them.
     */
    Page<CarCard> getCheapestCarCards(int page, int pageSize, LocalDate browseWallDate);

    /**
     * Public browse: page of most-recent cars. Pagination (offset/limit) and total count are computed
     * inside the DAO so callers do not have to compose them.
     */
    Page<CarCard> getMostRecentCarCards(int page, int pageSize, LocalDate browseWallDate);

    /** Public browse with filters. The price filters compare the same "from" price the cards show. */
    Page<CarCard> searchCarCards(CarSearchCriteria criteria);

    /**
     * Min, max, average and count of the "from" prices of the active cars with validated catalog brand/model that
     * have one. Each car contributes one price, the same as its card: the lowest among its offered periods that
     * still decide some day from today on. {@code excludeCarId} omits one car when editing (typically the current one).
     */
    Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            String brand, String model, Long excludeCarId);

    /**
     * Batched variant of {@link #findActiveDayPriceMarketInsightByBrandAndModel} for a whole page of cars, in one
     * query: for each asked car, the figures of the other cars of its brand and model, aggregated by the database.
     * A car with nothing to compare with is left out.
     */
    Map<Long, CarPriceMarketInsight> findActiveDayPriceMarketInsightsByCarIds(Collection<Long> carIds);
}
