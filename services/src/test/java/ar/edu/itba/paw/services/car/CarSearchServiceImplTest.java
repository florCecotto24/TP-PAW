package ar.edu.itba.paw.services.car;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;

import ar.edu.itba.paw.services.location.LocationService;

/**
 * Architectural rules under test:
 *   The search service no longer touches {@code CarDao}; the query/browse methods
 *   (cheapest, most-recent, search, owner cards, similar) moved to {@code CarServiceImpl}.
 *   The search service no longer reads any pagination policy: {@code uiPageSize} is supplied
 *       by the controller layer and threaded through {@code buildSearchCriteria}.
 */
@ExtendWith(MockitoExtension.class)
public class CarSearchServiceImplTest {

    @Mock
    private ReservationTimingPolicy reservationTimingPolicy;

    @Mock
    private LocationService locationService;

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-05-01T12:00:00Z"), ZoneOffset.UTC);

    @InjectMocks
    private CarSearchServiceImpl carSearchService;

    @Test
    public void testBuildSearchCriteriaWithFlexibleMonthSetsFlexibleSearchTrue() {
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .flexMonth(YearMonth.of(2026, 6))
                .build();
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        Assertions.assertTrue(criteria.isFlexibleSearch());
        Assertions.assertEquals(YearMonth.of(2026, 6), criteria.getFlexibleMonth());
        Assertions.assertNull(criteria.getFlexibleDays());
    }

    @Test
    public void testBuildSearchCriteriaWithFlexibleMonthAndDaysSetsFlexibleDays() {
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .flexMonth(YearMonth.of(2026, 8)).flexDays(7)
                .build();
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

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

    @Test
    void testBuildSearchCriteriaAddsTheNeighborhoodsNamedInTheText() {
        // 1.Arrange
        final Neighborhood palermo = Mockito.mock(Neighborhood.class);
        Mockito.when(palermo.getId()).thenReturn(5L);
        Mockito.when(palermo.getName()).thenReturn("Palermo");
        Mockito.when(locationService.findAllNeighborhoods()).thenReturn(List.of(palermo));
        final CarSearchRequest request = CarSearchRequest.builder()
                .page(0).uiPageSize(12)
                .query("palermp").neighborhoodIds(List.of(8L))
                .build();

        // 2.Act
        final CarSearchCriteria criteria = carSearchService.buildSearchCriteria(request);

        // 3.Assert
        Assertions.assertEquals(List.of(8L, 5L), criteria.getNeighborhoodIds());
    }
}
