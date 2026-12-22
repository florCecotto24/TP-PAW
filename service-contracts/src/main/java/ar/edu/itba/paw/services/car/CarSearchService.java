package ar.edu.itba.paw.services.car;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;

/** Public browse and search of the catalog, and the market figures of its prices. */
public interface CarSearchService {

    /**
     * Public browse ({@code GET /cars} with no owner, favorites or similar-car filter). Without any filter and
     * sorted by lowest price ({@code price,asc}) or newest ({@code date,desc}), it uses the precomputed
     * cheapest / most recent queries; otherwise the full search.
     */
    Page<CarCardWithMarket> browseCarCards(CarSearchRequest request);

    /**
     * Page of the cars of the same type as {@code carId}, without it, best rated first. Same rule as the public
     * browse: active cars with some day still offered.
     */
    Page<CarCardWithMarket> findSimilarCarCards(long carId, int page, int pageSize);

    /**
     * Builds {@link OwnerCarSearchCriteria} from raw owner-hub form parameters
     * (filters, sort, pagination defaults).
     */
    OwnerCarSearchCriteria buildOwnerCarSearchCriteria(
            long ownerId,
            List<Car.Type> category,
            List<Car.Transmission> transmission,
            List<Car.Powertrain> powertrain,
            BigDecimal priceMin,
            BigDecimal priceMax,
            List<Car.Status> carStatus,
            List<MinimumRating> rating,
            String textQuery,
            int page,
            int pageSize,
            String sort);

    /**
     * Market figures of the day prices of a brand and model.
     */
    Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            String brand, String model, Long excludeCarId);

    /**
     * Day prices of the cars of many brand and model pairs.
     */
    List<CarModelPriceSample> findActiveDayPricesForBrandModelPairs(List<String> brands, List<String> models);
}
