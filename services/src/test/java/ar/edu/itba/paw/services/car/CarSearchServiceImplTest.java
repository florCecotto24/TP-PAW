package ar.edu.itba.paw.services.car;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.models.util.search.SortOrder;
import ar.edu.itba.paw.persistence.car.CarSearchDao;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.services.location.LocationService;

@ExtendWith(MockitoExtension.class)
public class CarSearchServiceImplTest {

    /** The day of the fixed clock in the business zone; the mocked policy asks for no lead time. */
    private static final LocalDate BROWSE_DATE = LocalDate.of(2026, 5, 1);
    private static final CarCard CARD =
            CarCard.builder().carId(42L).status(Car.Status.ACTIVE).dayPrice(new BigDecimal("50")).build();
    private static final List<CarCardWithMarket> BADGED = List.of(new CarCardWithMarket(CARD, null));

    private static final List<Neighborhood> NEIGHBORHOODS = List.of(
            new Neighborhood(6L, "Boedo"),
            new Neighborhood(12L, "Flores"),
            new Neighborhood(13L, "Floresta"),
            new Neighborhood(21L, "Núñez"),
            new Neighborhood(22L, "Palermo"),
            new Neighborhood(36L, "Villa Crespo"));

    @Mock
    private CarSearchDao carSearchDao;

    @Mock
    private CarMarketInsightService carMarketInsightService;

    @Mock
    private ReservationTimingPolicy reservationTimingPolicy;

    @Mock
    private LocationService locationService;

    private CarSearchServiceImpl carSearchService;

    @BeforeEach
    void setUp() {
        carSearchService = new CarSearchServiceImpl(
                carSearchDao, carMarketInsightService, reservationTimingPolicy, locationService,
                Clock.fixed(Instant.parse("2026-05-01T12:00:00Z"), ZoneOffset.UTC));
    }

    // ---- Public browse: which query answers it is the service's decision ----

    @Test
    public void testAnUnfilteredBrowseByLowestPriceUsesTheCheapestQuery() {
        // 1. Arrange
        final Page<CarCard> cheapest = new Page<>(List.of(CARD), 0, 12, 0);
        Mockito.when(carSearchDao.getCheapestCarCards(0, 12, BROWSE_DATE)).thenReturn(cheapest);
        Mockito.when(carMarketInsightService.withMarketContext(cheapest)).thenReturn(cheapest.withContent(BADGED));

        // 2. Act
        final Page<CarCardWithMarket> result = carSearchService.browseCarCards(
                CarSearchRequest.builder().sort(SortOrder.PRICE_ASC).page(0).uiPageSize(12).build());

        // 3. Assert
        Assertions.assertEquals(BADGED, result.getContent());
    }

    @Test
    public void testFindSimilarCarCardsLooksFromTheFirstBookableDay() {
        // 1. Arrange
        final Page<CarCard> similar = new Page<>(List.of(CARD), 1, 4, 5);
        Mockito.when(carSearchDao.findSimilarCarCards(7L, 1, 4, BROWSE_DATE)).thenReturn(similar);
        Mockito.when(carMarketInsightService.withMarketContext(similar)).thenReturn(similar.withContent(BADGED));

        // 2. Act
        final Page<CarCardWithMarket> result = carSearchService.findSimilarCarCards(7L, 1, 4);

        // 3. Assert
        Assertions.assertEquals(BADGED, result.getContent());
    }

    @Test
    public void testAFilteredBrowseUsesTheFullSearch() {
        // 1. Arrange — choosing two of the three market bands is a filter
        final CarSearchRequest request = CarSearchRequest.builder()
                .sort(SortOrder.PRICE_ASC).page(0).uiPageSize(12)
                .priceMarketPositions(List.of(PriceMarketPosition.BELOW_MARKET, PriceMarketPosition.AT_MARKET))
                .build();
        final Page<CarCard> searched = new Page<>(List.of(CARD), 0, 12, 0);
        Mockito.when(carSearchDao.searchCarCards(ArgumentMatchers.argThat(
                criteria -> criteria != null && criteria.getPriceMarketPositions().size() == 2))).thenReturn(searched);
        Mockito.when(carMarketInsightService.withMarketContext(searched)).thenReturn(searched.withContent(BADGED));

        // 2. Act
        final Page<CarCardWithMarket> result = carSearchService.browseCarCards(request);

        // 3. Assert
        Assertions.assertEquals(BADGED, result.getContent());
    }

    @Test
    public void testEveryMarketBandIsNoFilterSoTheShortcutStillApplies() {
        // 1. Arrange
        final Page<CarCard> recent = new Page<>(List.of(CARD), 0, 12, 0);
        Mockito.when(carSearchDao.getMostRecentCarCards(0, 12, BROWSE_DATE)).thenReturn(recent);
        Mockito.when(carMarketInsightService.withMarketContext(recent)).thenReturn(recent.withContent(BADGED));

        // 2. Act
        final Page<CarCardWithMarket> result = carSearchService.browseCarCards(CarSearchRequest.builder()
                .sort(SortOrder.NEWEST).page(0).uiPageSize(12)
                .priceMarketPositions(List.of(PriceMarketPosition.values()))
                .build());

        // 3. Assert
        Assertions.assertEquals(BADGED, result.getContent());
    }

    @Test
    public void testBuildSearchCriteriaWithFlexibleMonthSetsFlexibleSearchTrue() {
        // 1.Arrange
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .flexMonth(YearMonth.of(2026, 6))
                .build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertTrue(criteria.isFlexibleSearch());
        Assertions.assertEquals(YearMonth.of(2026, 6), criteria.getFlexibleMonth());
        Assertions.assertNull(criteria.getFlexibleDays());
    }

    @Test
    public void testBuildSearchCriteriaWithFlexibleMonthAndDaysSetsFlexibleDays() {
        // 1.Arrange
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .flexMonth(YearMonth.of(2026, 8)).flexDays(7)
                .build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertTrue(criteria.isFlexibleSearch());
        Assertions.assertEquals(YearMonth.of(2026, 8), criteria.getFlexibleMonth());
        Assertions.assertEquals(Integer.valueOf(7), criteria.getFlexibleDays());
    }

    @Test
    void testBuildSearchCriteriaTurnsTheDatesIntoARangeOfWallDays() {
        // 1.Arrange
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .from(LocalDate.of(2026, 6, 10)).until(LocalDate.of(2026, 6, 12))
                .build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertEquals(3L, criteria.getRangeLengthDays());
        Assertions.assertFalse(criteria.isFlexibleSearch());
    }

    @Test
    void testBuildSearchCriteriaPutsInvertedDatesInOrder() {
        // 1.Arrange
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .from(LocalDate.of(2026, 6, 12)).until(LocalDate.of(2026, 6, 10))
                .build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertEquals(3L, criteria.getRangeLengthDays());
    }

    @Test
    void testBuildSearchCriteriaKeepsAnAskedNeighborhoodThatDoesNotExist() {
        // 1.Arrange
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .neighborhoodIds(List.of(999L))
                .build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertEquals(List.of(999L), criteria.getNeighborhoodIds());
    }

    @ParameterizedTest
    @CsvSource({"palermo, 22", "palermp, 22", "villa crespo, 36", "flores, 12", "nunez, 21"})
    void testBuildSearchCriteriaRecognizesTheNeighborhoodTheTextNames(final String query, final long neighborhoodId) {
        // 1.Arrange
        Mockito.when(locationService.findAllNeighborhoods()).thenReturn(NEIGHBORHOODS);
        final CarSearchRequest request = CarSearchRequest.builder().page(0).uiPageSize(12).query(query).build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertEquals(List.of(neighborhoodId), criteria.getQueryNeighborhoodIds());
    }

    @ParameterizedTest
    @ValueSource(strings = {"pajero", "toledo", "golf palermo"})
    void testBuildSearchCriteriaDoesNotTakeAnotherTextForANeighborhood(final String query) {
        // 1.Arrange
        Mockito.when(locationService.findAllNeighborhoods()).thenReturn(NEIGHBORHOODS);
        final CarSearchRequest request = CarSearchRequest.builder().page(0).uiPageSize(12).query(query).build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertEquals(List.of(), criteria.getQueryNeighborhoodIds());
    }

    @Test
    void testBuildSearchCriteriaKeepsTheAskedNeighborhoodsApartFromTheNamedOne() {
        // 1.Arrange
        Mockito.when(locationService.findAllNeighborhoods()).thenReturn(NEIGHBORHOODS);
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .query("palermo").neighborhoodIds(List.of(12L))
                .build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertEquals(List.of(12L), criteria.getNeighborhoodIds());
    }
}
