package ar.edu.itba.paw.util;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import ar.edu.itba.paw.models.domain.location.Neighborhood;

class NeighborhoodNameMatcherTest {

    private static final List<Neighborhood> CITY = List.of(
            new Neighborhood(1L, "Palermo"),
            new Neighborhood(2L, "Flores"),
            new Neighborhood(3L, "Floresta"),
            new Neighborhood(4L, "Boedo"),
            new Neighborhood(5L, "Núñez"),
            new Neighborhood(6L, "Villa Crespo"));

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "   ")
    void testIdsNamedByReturnsEmptyWithoutText(final String query) {
        // 1.Arrange / 2.Act
        final List<Long> ids = NeighborhoodNameMatcher.idsNamedBy(query, CITY, 1);

        // 3.Assert
        Assertions.assertTrue(ids.isEmpty());
    }

    @Test
    void testIdsNamedByReturnsEmptyWithoutNeighborhoods() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertTrue(NeighborhoodNameMatcher.idsNamedBy("palermo", null, 1).isEmpty());
        Assertions.assertTrue(NeighborhoodNameMatcher.idsNamedBy("palermo", List.of(), 1).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"PALERMO, 1", "flores, 2", "nunez, 5", "núñez, 5", "'  villa   crespo ', 6"})
    void testIdsNamedByIgnoresCaseAccentsAndExtraSpaces(final String query, final long expectedId) {
        // 1.Arrange / 2.Act
        final List<Long> ids = NeighborhoodNameMatcher.idsNamedBy(query, CITY, 0);

        // 3.Assert
        Assertions.assertEquals(List.of(expectedId), ids);
    }

    @ParameterizedTest
    @CsvSource({"palerno, 1", "vila crespo, 6", "florres, 2"})
    void testIdsNamedByToleratesOneTypo(final String query, final long expectedId) {
        // 1.Arrange / 2.Act
        final List<Long> ids = NeighborhoodNameMatcher.idsNamedBy(query, CITY, 1);

        // 3.Assert
        Assertions.assertEquals(List.of(expectedId), ids);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pajero", "toledo", "golf palermo", "crespo", "zorroland"})
    void testIdsNamedByReturnsEmptyWhenTheWholeTextIsNotAName(final String query) {
        // 1.Arrange / 2.Act
        final List<Long> ids = NeighborhoodNameMatcher.idsNamedBy(query, CITY, 1);

        // 3.Assert
        Assertions.assertTrue(ids.isEmpty());
    }
}
