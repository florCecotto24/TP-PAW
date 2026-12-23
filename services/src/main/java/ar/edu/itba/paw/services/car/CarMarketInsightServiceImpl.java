package ar.edu.itba.paw.services.car;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;

@Service
public class CarMarketInsightServiceImpl implements CarMarketInsightService {

    private final CarService carService;
    private final CarSearchService carSearchService;
    private final CarModelService carModelService;

    @Autowired
    public CarMarketInsightServiceImpl(
            @Lazy final CarService carService,
            @Lazy final CarSearchService carSearchService,
            final CarModelService carModelService) {
        this.carService = carService;
        this.carSearchService = carSearchService;
        this.carModelService = carModelService;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarPriceMarketInsight> getPriceMarketInsightForModel(
            final long modelId, final Long excludeCarId) {
        final CarModel model = carModelService.findById(modelId)
                .orElseThrow(() -> new CarModelNotFoundException(modelId));
        if (excludeCarId != null) {
            carService.getCarById(excludeCarId)
                    .flatMap(Car::getCarModel)
                    .filter(carModel -> carModel.getId() == modelId)
                    .orElseThrow(() -> new CarNotFoundException(excludeCarId));
        }
        final long minimumCars = excludeCarId == null ? CarPriceMarketInsight.MIN_COMPARABLE_CARS : 1;
        return carSearchService.findActiveDayPriceMarketInsightByBrandAndModel(
                        model.getBrand().getName(), model.getName(), excludeCarId)
                .filter(insight -> insight.getSampleCount() >= minimumCars);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ConsumerCarCardMarketContext> resolveConsumerPriceMarketContexts(
            final List<CarCard> cards) {
        return contextsByCarId(cards);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> withMarketContext(final Page<CarCard> cards) {
        return CarCardWithMarket.page(cards, contextsByCarId(cards.getContent()));
    }

    private Map<Long, ConsumerCarCardMarketContext> contextsByCarId(final List<CarCard> cards) {
        if (cards == null || cards.isEmpty()) {
            return Map.of();
        }
        final Map<Long, CarPriceMarketInsight> insights = carSearchService.findActiveDayPriceMarketInsightsByCarIds(
                cards.stream().map(CarCard::getCarId).collect(Collectors.toList()));
        final Map<Long, ConsumerCarCardMarketContext> contexts = new HashMap<>();
        for (final CarCard card : cards) {
            Optional.ofNullable(insights.get(card.getCarId()))
                    .flatMap(insight -> ConsumerCarCardMarketContext.fromInsight(insight, card.getDayPrice()))
                    .ifPresent(ctx -> contexts.put(card.getCarId(), ctx));
        }
        return contexts;
    }
}
