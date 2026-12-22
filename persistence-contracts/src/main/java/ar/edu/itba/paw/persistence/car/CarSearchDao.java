package ar.edu.itba.paw.persistence.car;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;

/**
 * Public car browse: the search with filters, the cheapest and newest shortcuts, similar cars, and the market
 * prices of a model. Only cars that are active, have some day still offered and whose owner is not blocked.
 * {@code browseWallDate} is the first day that can be booked; null means today.
 */
public interface CarSearchDao {

    /**
     * Returns at most {@code limit} bookable cars of the same type as the reference car, best rated first,
     * excluding the reference car and optionally the cars of one owner.
     */
    List<CarCard> findSimilarCarCards(long carId, int limit, LocalDate browseWallDate, Long excludeOwnerUserId);

    /**
     * Public browse: page of cheapest cars. Pagination (offset/limit) and total count are computed
     * inside the DAO so callers do not have to compose them.
     */
    Page<CarCard> getCheapestCarCards(int page, int pageSize, LocalDate browseWallDate, Long excludeOwnerUserId);

    /**
     * Public browse: page of most-recent cars. Pagination (offset/limit) and total count are computed
     * inside the DAO so callers do not have to compose them.
     */
    Page<CarCard> getMostRecentCarCards(int page, int pageSize, LocalDate browseWallDate, Long excludeOwnerUserId);

    /** Public browse with filters. The price filters compare the same "from" price the cards show. */
    Page<CarCard> searchCarCards(CarSearchCriteria criteria);

    /**
     * Min, max, average and count of the "from" prices of the active cars with validated catalog brand/model that
     * have one. Each car contributes one price, the same as its card: see
     * {@link CarAvailabilityDao#findMinOfferedDayPriceByCarIds}. {@code excludeCarId} omits one car when editing
     * (typically the current one).
     */
    Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            String brand, String model, Long excludeCarId);

    /**
     * Batched variant of {@link #findActiveDayPriceMarketInsightByBrandAndModel}: one row per
     * eligible active car (same brand/model, catalog validated, owner not blocked, with a "from"
     * price) across every {@code (brands.get(i), models.get(i))} pair, in a single round trip. Callers group by brand/model and aggregate min/max/average per card,
     * excluding that card's own sample, instead of issuing one query per card. Parallel lists (rather
     * than a list of pairs) so callers/tests can pass and match plain {@code List<String>} literals.
     */
    List<CarModelPriceSample> findActiveDayPricesForBrandModelPairs(List<String> brands, List<String> models);
}
