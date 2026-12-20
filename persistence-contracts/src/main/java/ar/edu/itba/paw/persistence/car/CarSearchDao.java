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
 * prices of a model. Only cars that are active, bookable and whose owner is not blocked.
 */
public interface CarSearchDao {

    /**
     * Returns at most {@code limit} active cars with the same type/powertrain/transmission as the reference car,
     * excluding the reference car and optionally the owner.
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

    /** Public car-card search across {@code cars} joined with {@code car_availability}. */
    Page<CarCard> searchCarCards(CarSearchCriteria criteria);

    /**
     * Min, max, average and count of per-car minimum {@code day_price} values from active cars with
     * validated catalog brand/model and at least one {@code car_availability} row (kind = 'offered').
     * Each car contributes one price ({@code MIN(day_price)} across its offered segments), matching browse-card
     * pricing. {@code excludeCarId} omits one car when editing (typically the current one).
     */
    Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            String brand, String model, Long excludeCarId);

    /**
     * Batched variant of {@link #findActiveDayPriceMarketInsightByBrandAndModel}: one row per
     * eligible active car (same brand/model, catalog validated, owner not blocked, at least one
     * {@code offered} availability) across every {@code (brands.get(i), models.get(i))} pair, in a
     * single round trip. Callers group by brand/model and aggregate min/max/average per card,
     * excluding that card's own sample, instead of issuing one query per card. Parallel lists (rather
     * than a list of pairs) so callers/tests can pass and match plain {@code List<String>} literals.
     */
    List<CarModelPriceSample> findActiveDayPricesForBrandModelPairs(List<String> brands, List<String> models);
}
