package ar.edu.itba.paw.persistence.car;

import java.util.List;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.car.CarBrandDao;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class CarBrandJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private CarBrandDao dao;

    @PersistenceContext
    private EntityManager em;

    @Test
    void testCreatePersistsBrandWithGivenValidatedFlag() {
        // 1. Arrange — empty catalog (each test runs in its own rolled-back transaction).

        // 2. Act
        final CarBrand created = dao.create("Toyota", false);
        em.flush();

        // 3. Assert — verify state with JdbcTemplate, not by re-reading via the DAO.
        final String name = jdbcTemplate.queryForObject(
                "SELECT name FROM car_brands WHERE id = ?", String.class, created.getId());
        final Boolean validated = jdbcTemplate.queryForObject(
                "SELECT validated FROM car_brands WHERE id = ?", Boolean.class, created.getId());
        Assertions.assertEquals("Toyota", name);
        Assertions.assertFalse(validated);
    }

    @Test
    void testFindByNameIgnoreCaseMatchesRegardlessOfCasing() {
        // 1. Arrange
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Mercedes-Benz", true);

        // 2. Act
        final Optional<CarBrand> result = dao.findByNameIgnoreCase("mercedes-benz");

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertEquals("Mercedes-Benz", result.get().getName());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void testFindByNameIgnoreCaseReturnsEmptyForBlankInput(final String name) {
        // 1. Arrange
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Honda", true);

        // 2. Act
        final Optional<CarBrand> result = dao.findByNameIgnoreCase(name);

        // 3. Assert
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    void testFindPageWithNullValidatedBringsTheValidatedBrandsFirst() {
        // 1. Arrange
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "zeta", true);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Alpha", false);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Beta", true);

        // 2. Act
        final Page<CarBrand> page = dao.findPage(null, false, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of("Beta", "zeta", "Alpha"), names(page));
    }

    @Test
    void testFindPageReturnsTheRowsAfterTheFirstPageAndTheWholeTotal() {
        // 1. Arrange
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "zeta", true);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Alpha", false);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Beta", true);

        // 2. Act
        final Page<CarBrand> page = dao.findPage(null, false, 1, 2);

        // 3. Assert
        Assertions.assertEquals(List.of("Alpha"), names(page));
        Assertions.assertEquals(3L, page.getTotalItems());
    }

    @Test
    void testFindPageHasOnlyTheValidatedBrands() {
        // 1. Arrange
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Honda", true);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Otro", false);

        // 2. Act
        final Page<CarBrand> page = dao.findPage(true, false, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of("Honda"), names(page));
        Assertions.assertEquals(1L, page.getTotalItems());
    }

    @Test
    void testFindPageHasOnlyThePendingBrands() {
        // 1. Arrange
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Honda", true);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Otro", false);

        // 2. Act
        final Page<CarBrand> page = dao.findPage(false, false, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of("Otro"), names(page));
        Assertions.assertEquals(1L, page.getTotalItems());
    }

    @ParameterizedTest
    @CsvSource(value = {"null, Fiat;Zanella", "true, Fiat", "false, Zanella"}, nullValues = "null")
    void testFindPageWithPendingModelsLeavesOutTheOtherBrands(final Boolean validated, final String expected) {
        // 1. Arrange — two brands with a pending model, one with a validated model and one without models
        insertBrandWithModel("Zanella", false, false);
        insertBrandWithModel("Fiat", true, false);
        insertBrandWithModel("Honda", true, true);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Otro", false);

        // 2. Act
        final Page<CarBrand> page = dao.findPage(validated, true, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of(expected.split(";")), names(page));
        Assertions.assertEquals(expected.split(";").length, page.getTotalItems());
    }

    @Test
    void testFindPageHasABrandWithSeveralPendingModelsOnce() {
        // 1. Arrange
        insertBrandWithModel("Fiat", true, false);
        jdbcTemplate.update("INSERT INTO car_models (brand_id, name, validated, type)"
                + " SELECT id, 'Second', FALSE, 'SEDAN' FROM car_brands");

        // 2. Act
        final Page<CarBrand> page = dao.findPage(null, true, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of("Fiat"), names(page));
        Assertions.assertEquals(1L, page.getTotalItems());
    }

    private void insertBrandWithModel(final String name, final boolean validated, final boolean modelValidated) {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", name, validated);
        jdbcTemplate.update("INSERT INTO car_models (brand_id, name, validated, type)"
                + " SELECT id, 'First', ?, 'SEDAN' FROM car_brands WHERE name = ?", modelValidated, name);
    }

    @Test
    void testFindPageReturnsEmptyPageWhenNoBrandsMatch() {
        // 1. Arrange — empty catalog.

        // 2. Act
        final Page<CarBrand> page = dao.findPage(null, false, 0, 10);

        // 3. Assert
        Assertions.assertTrue(page.getContent().isEmpty());
        Assertions.assertEquals(0L, page.getTotalItems());
    }

    @Test
    void testDeleteByIdRemovesOnlyThatBrand() {
        // 1. Arrange
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Honda", true);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Otro", false);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Otro");

        // 2. Act
        dao.deleteById(brandId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                List.of("Honda"), jdbcTemplate.queryForList("SELECT name FROM car_brands", String.class));
    }

    @Test
    void testFindByIdForUpdateRereadsABrandAlreadyLoadedInMemory() {
        // 1. Arrange - the brand is in the persistence context, then its row changes underneath
        final long brandId = loadedPendingBrandId();
        jdbcTemplate.update("UPDATE car_brands SET validated = TRUE WHERE id = ?", brandId);

        // 2. Act
        final CarBrand locked = dao.findByIdForUpdate(brandId).orElseThrow();

        // 3. Assert
        Assertions.assertTrue(locked.isValidated());
    }

    @Test
    void testFindByIdForUpdateIsEmptyForABrandDeletedAfterItWasLoaded() {
        // 1. Arrange
        final long brandId = loadedPendingBrandId();
        jdbcTemplate.update("DELETE FROM car_brands WHERE id = ?", brandId);

        // 2. Act
        final Optional<CarBrand> locked = dao.findByIdForUpdate(brandId);

        // 3. Assert
        Assertions.assertTrue(locked.isEmpty());
    }

    private long loadedPendingBrandId() {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Otro", false);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Otro");
        em.find(CarBrand.class, brandId);
        return brandId;
    }

    private static List<String> names(final Page<CarBrand> page) {
        return page.getContent().stream().map(CarBrand::getName).toList();
    }
}
