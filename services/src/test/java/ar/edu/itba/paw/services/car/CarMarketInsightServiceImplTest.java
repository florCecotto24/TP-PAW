package ar.edu.itba.paw.services.car;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;

@ExtendWith(MockitoExtension.class)
class CarMarketInsightServiceImplTest {

    private static final long MODEL_ID = 10L;

    @Mock
    private CarService carService;

    @Mock
    private CarSearchService carSearchService;
    @Mock
    private CarModelService carModelService;

    private CarMarketInsightServiceImpl insightService;

    @BeforeEach
    void setUp() {
        insightService = new CarMarketInsightServiceImpl(carService, carSearchService, carModelService);
    }

    private static CarModel model(final long id, final String name) {
        final CarBrand brand = CarBrand.builder().id(1L).name("Toyota").validated(true).build();
        return CarModel.builder().id(id).brand(brand).name(name).validated(true).type(Car.Type.SEDAN).build();
    }

    private static Car carOf(final CarModel model) {
        final Car car = Car.builder()
                .id(42L)
                .owner(User.identities(2L, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        car.setCarModel(model);
        return car;
    }

    private static CarPriceMarketInsight insightOf(final long cars) {
        return new CarPriceMarketInsight(
                new BigDecimal("10000.00"), new BigDecimal("15000.00"), new BigDecimal("12500.50"), cars);
    }

    @Test
    void testTheInsightOfAModelCoversAllItsCars() {
        // 1. Arrange
        final CarPriceMarketInsight insight = insightOf(2L);
        Mockito.when(carModelService.findById(MODEL_ID)).thenReturn(Optional.of(model(MODEL_ID, "Corolla")));
        Mockito.when(carSearchService.findActiveDayPriceMarketInsightByBrandAndModel("Toyota", "Corolla", null))
                .thenReturn(Optional.of(insight));

        // 2. Act
        final Optional<CarPriceMarketInsight> result = insightService.getPriceMarketInsightForModel(MODEL_ID, null);

        // 3. Assert
        Assertions.assertEquals(Optional.of(insight), result);
    }

    @Test
    void testAModelWithASingleCarHasNoInsight() {
        // 1. Arrange
        Mockito.when(carModelService.findById(MODEL_ID)).thenReturn(Optional.of(model(MODEL_ID, "Corolla")));
        Mockito.when(carSearchService.findActiveDayPriceMarketInsightByBrandAndModel("Toyota", "Corolla", null))
                .thenReturn(Optional.of(insightOf(1L)));

        // 2. Act
        final Optional<CarPriceMarketInsight> result = insightService.getPriceMarketInsightForModel(MODEL_ID, null);

        // 3. Assert
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    void testACarIsComparedEvenWithASingleOtherCar() {
        // 1. Arrange
        final CarModel corolla = model(MODEL_ID, "Corolla");
        final CarPriceMarketInsight insight = insightOf(1L);
        Mockito.when(carModelService.findById(MODEL_ID)).thenReturn(Optional.of(corolla));
        Mockito.when(carService.getCarById(42L)).thenReturn(Optional.of(carOf(corolla)));
        Mockito.when(carSearchService.findActiveDayPriceMarketInsightByBrandAndModel("Toyota", "Corolla", 42L))
                .thenReturn(Optional.of(insight));

        // 2. Act
        final Optional<CarPriceMarketInsight> result = insightService.getPriceMarketInsightForModel(MODEL_ID, 42L);

        // 3. Assert
        Assertions.assertEquals(Optional.of(insight), result);
    }

    @Test
    void testTheInsightOfAMissingModelIsNotFound() {
        // 1. Arrange
        Mockito.when(carModelService.findById(MODEL_ID)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarModelNotFoundException.class,
                () -> insightService.getPriceMarketInsightForModel(MODEL_ID, null));
    }

    @Test
    void testExcludingACarOfAnotherModelIsNotFound() {
        // 1. Arrange
        Mockito.when(carModelService.findById(MODEL_ID)).thenReturn(Optional.of(model(MODEL_ID, "Corolla")));
        Mockito.when(carService.getCarById(42L)).thenReturn(Optional.of(carOf(model(99L, "Etios"))));

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> insightService.getPriceMarketInsightForModel(MODEL_ID, 42L));
    }

    @Test
    void testExcludingACarWithoutAModelIsNotFound() {
        // 1. Arrange
        Mockito.when(carModelService.findById(MODEL_ID)).thenReturn(Optional.of(model(MODEL_ID, "Corolla")));
        Mockito.when(carService.getCarById(42L)).thenReturn(Optional.of(carOf(null)));

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> insightService.getPriceMarketInsightForModel(MODEL_ID, 42L));
    }

    @Test
    void testResolveConsumerPriceMarketContextsWhenSampleCountBelowTwo() {
        // 1. Arrange
        final CarCard card = CarCard.builder()
                .carId(5L).brand("Toyota").model("Corolla").coverPictureId(1L)
                .dayPrice(new BigDecimal("9000.00")).status(Car.Status.ACTIVE).build();
        Mockito.when(carSearchService.findActiveDayPricesForBrandModelPairs(List.of("Toyota"), List.of("Corolla")))
                .thenReturn(List.of(new CarModelPriceSample("Toyota", "Corolla", 6L, new BigDecimal("8000.00"))));

        // 2. Act
        final Map<Long, ConsumerCarCardMarketContext> contexts =
                insightService.resolveConsumerPriceMarketContexts(List.of(card));

        // 3. Assert
        Assertions.assertTrue(contexts.isEmpty());
    }

    @Test
    void testResolveConsumerPriceMarketContextsSkipsTheOnlyCarOfItsModel() {
        // 1. Arrange
        final CarCard card = CarCard.builder()
                .carId(5L).brand("Toyota").model("Corolla").coverPictureId(1L)
                .dayPrice(new BigDecimal("9000.00")).status(Car.Status.ACTIVE).build();
        Mockito.when(carSearchService.findActiveDayPricesForBrandModelPairs(List.of("Toyota"), List.of("Corolla")))
                .thenReturn(List.of(new CarModelPriceSample("Toyota", "Corolla", 5L, new BigDecimal("9000.00"))));

        // 2. Act
        final Map<Long, ConsumerCarCardMarketContext> contexts =
                insightService.resolveConsumerPriceMarketContexts(List.of(card));

        // 3. Assert
        Assertions.assertTrue(contexts.isEmpty());
    }

    @Test
    void testResolveConsumerPriceMarketContextsReturnsPositionWhenComparable() {
        // 1. Arrange
        final CarCard card = CarCard.builder()
                .carId(5L).brand("Toyota").model("Corolla").coverPictureId(1L)
                .dayPrice(new BigDecimal("9000.00")).status(Car.Status.ACTIVE).build();
        Mockito.when(carSearchService.findActiveDayPricesForBrandModelPairs(List.of("Toyota"), List.of("Corolla")))
                .thenReturn(List.of(
                        new CarModelPriceSample("Toyota", "Corolla", 6L, new BigDecimal("8000.00")),
                        new CarModelPriceSample("Toyota", "Corolla", 7L, new BigDecimal("12000.00"))));

        // 2. Act
        final Map<Long, ConsumerCarCardMarketContext> contexts =
                insightService.resolveConsumerPriceMarketContexts(List.of(card));

        // 3. Assert
        Assertions.assertEquals(1, contexts.size());
        Assertions.assertEquals(PriceMarketPosition.BELOW_MARKET, contexts.get(5L).getPosition());
    }

    @Test
    void testResolveConsumerPriceMarketContextsIssuesOneDaoCallForMultipleCardsSharingModel() {
        // 1. Arrange
        final CarCard cardA = CarCard.builder()
                .carId(5L).brand("Toyota").model("Corolla").coverPictureId(1L)
                .dayPrice(new BigDecimal("9000.00")).status(Car.Status.ACTIVE).build();
        final CarCard cardB = CarCard.builder()
                .carId(6L).brand("Toyota").model("Corolla").coverPictureId(1L)
                .dayPrice(new BigDecimal("11000.00")).status(Car.Status.ACTIVE).build();
        Mockito.when(carSearchService.findActiveDayPricesForBrandModelPairs(List.of("Toyota"), List.of("Corolla")))
                .thenReturn(List.of(
                        new CarModelPriceSample("Toyota", "Corolla", 5L, new BigDecimal("9000.00")),
                        new CarModelPriceSample("Toyota", "Corolla", 6L, new BigDecimal("11000.00")),
                        new CarModelPriceSample("Toyota", "Corolla", 7L, new BigDecimal("10000.00"))));

        // 2. Act
        final Map<Long, ConsumerCarCardMarketContext> contexts =
                insightService.resolveConsumerPriceMarketContexts(List.of(cardA, cardB));

        // 3. Assert
        Assertions.assertEquals(2, contexts.size());
    }

    @Test
    void testTheCardsOfAPageKeepItsNumbersAndGetTheirBadge() {
        // 1. Arrange
        final CarCard card = CarCard.builder()
                .carId(5L).brand("Toyota").model("Corolla").coverPictureId(1L)
                .dayPrice(new BigDecimal("9000.00")).status(Car.Status.ACTIVE).build();
        Mockito.when(carSearchService.findActiveDayPricesForBrandModelPairs(List.of("Toyota"), List.of("Corolla")))
                .thenReturn(List.of(
                        new CarModelPriceSample("Toyota", "Corolla", 6L, new BigDecimal("8000.00")),
                        new CarModelPriceSample("Toyota", "Corolla", 7L, new BigDecimal("12000.00"))));

        // 2. Act
        final Page<CarCardWithMarket> page =
                insightService.withMarketContext(new Page<>(List.of(card), 1, 12, 13));

        // 3. Assert
        Assertions.assertEquals(PriceMarketPosition.BELOW_MARKET, page.getContent().get(0).marketContext().getPosition());
        Assertions.assertEquals(1, page.getCurrentPage());
        Assertions.assertEquals(13, page.getTotalItems());
    }
}
