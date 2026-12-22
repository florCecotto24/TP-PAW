package ar.edu.itba.paw.services.car;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;

/**
 * Brand/model day-price market insight for browse badges and owner pricing UI.
 * Persistence reads go through {@link CarService}; aggregation is in-memory (no {@code CarDao}).
 */
public interface CarMarketInsightService {

    /**
     * Day-price statistics of the cars of a model on the market. With {@code excludeCarId}, of the other cars of
     * the model, however few; without it, of all of them, when there are at least
     * {@link CarPriceMarketInsight#MIN_COMPARABLE_CARS}. Empty when there are not enough cars.
     *
     * @throws ar.edu.itba.paw.exception.car.CarModelNotFoundException when the model does not exist
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when {@code excludeCarId} is not a car of the model
     */
    Optional<CarPriceMarketInsight> getPriceMarketInsightForModel(long modelId, Long excludeCarId);

    /** Market badge context per car id. A missing key means no badge for that card. */
    Map<Long, ConsumerCarCardMarketContext> resolveConsumerPriceMarketContexts(List<CarCard> cards);

    /** The same page, each card with its market badge context. */
    Page<CarCardWithMarket> withMarketContext(Page<CarCard> cards);
}
