package ar.edu.itba.paw.persistence.location;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class CabaNeighborhoodCatalogTest extends DaoIntegrationTestSupport {

    @Autowired
    private CabaNeighborhoodCatalog catalog;

    @Test
    void testFindAllNeighborhoodsReturnsEveryRowFromSeed() {
        // 1.Arrange
        final Long expectedRowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM neighborhoods", Long.class);

        // 2.Act
        final List<Neighborhood> all = catalog.findAllNeighborhoods();

        // 3.Assert
        Assertions.assertNotNull(expectedRowCount);
        Assertions.assertEquals(expectedRowCount.intValue(), all.size());
    }

    @Test
    void testFindAllNeighborhoodsReturnsCaseInsensitiveAlphabeticalOrder() {
        // 1.Arrange / 2.Act
        final List<Neighborhood> all = catalog.findAllNeighborhoods();

        // 3.Assert
        for (int i = 1; i < all.size(); i++) {
            final String previous = all.get(i - 1).getName();
            final String current = all.get(i).getName();
            Assertions.assertTrue(
                    String.CASE_INSENSITIVE_ORDER.compare(previous, current) <= 0,
                    "out of order at index " + i + ": '" + previous + "' should not follow '" + current + "'");
        }
    }

    @Test
    void testFindPageBringsTheRowsOfTheAskedPageByName() {
        // 1.Arrange
        final List<Long> expectedIds = jdbcTemplate.queryForList(
                "SELECT id FROM neighborhoods ORDER BY LOWER(name), id LIMIT 5 OFFSET 5", Long.class);

        // 2.Act
        final Page<Neighborhood> page = catalog.findPage(1, 5);

        // 3.Assert
        Assertions.assertEquals(
                expectedIds, page.getContent().stream().map(Neighborhood::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindPageCountsEveryRow() {
        // 1.Arrange
        final Long expectedTotal = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM neighborhoods", Long.class);

        // 2.Act
        final Page<Neighborhood> page = catalog.findPage(0, 5);

        // 3.Assert
        Assertions.assertEquals(expectedTotal, page.getTotalItems());
    }

    @Test
    void testFindPageCountsTheRowsOfTheTable() {
        // 1.Arrange - a row that was not there when the catalog was loaded
        final Long loaded = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM neighborhoods", Long.class);
        jdbcTemplate.update("INSERT INTO neighborhoods (id, name) VALUES (?, ?)", 9_001L, "Zona de prueba");

        // 2.Act
        final Page<Neighborhood> page = catalog.findPage(0, 5);

        // 3.Assert
        Assertions.assertEquals(loaded + 1, page.getTotalItems());
    }

    @Test
    void testFindPagePastTheEndIsEmptyAndKeepsTheTotal() {
        // 1.Arrange
        final Long expectedTotal = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM neighborhoods", Long.class);

        // 2.Act
        final Page<Neighborhood> page = catalog.findPage(1_000, 5);

        // 3.Assert
        Assertions.assertTrue(page.getContent().isEmpty());
        Assertions.assertEquals(expectedTotal, page.getTotalItems());
    }

    @Test
    void testFindNeighborhoodByIdReturnsRowWhenPresent() {
        // 1.Arrange
        final String expectedName = jdbcTemplate.queryForObject(
                "SELECT name FROM neighborhoods WHERE id = ?", String.class, 22L);

        // 2.Act
        final Optional<Neighborhood> found = catalog.findNeighborhoodById(22L);

        // 3.Assert
        Assertions.assertTrue(found.isPresent());
        Assertions.assertEquals(22L, found.get().getId());
        Assertions.assertEquals(expectedName, found.get().getName());
    }

    @Test
    void testFindNeighborhoodByIdReturnsEmptyWhenAbsent() {
        // 1.Arrange / 2.Act
        final Optional<Neighborhood> found = catalog.findNeighborhoodById(9_999_999L);

        // 3.Assert
        Assertions.assertTrue(found.isEmpty());
    }
}
