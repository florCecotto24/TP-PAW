package ar.edu.itba.paw.persistence.car;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class CarModelJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private CarModelDao dao;

    @PersistenceContext
    private EntityManager em;

    private long brandId;
    private long otherBrandId;

    @BeforeEach
    void seedCatalog() {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Honda", true);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Toyota", true);
        brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Honda");
        otherBrandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Toyota");
    }

    @Test
    void testCreatePersistsModelWithBrandValidatedAndType() {
        // 1. Arrange — only the parent brand is seeded by @BeforeEach.

        // 2. Act
        final CarModel created = dao.create(brandId, "Civic", false, Car.Type.SEDAN);
        em.flush();

        // 3. Assert — verify state with JdbcTemplate, not by re-reading via the DAO.
        final Long persistedBrandId = jdbcTemplate.queryForObject(
                "SELECT brand_id FROM car_models WHERE id = ?", Long.class, created.getId());
        final String name = jdbcTemplate.queryForObject(
                "SELECT name FROM car_models WHERE id = ?", String.class, created.getId());
        final Boolean validated = jdbcTemplate.queryForObject(
                "SELECT validated FROM car_models WHERE id = ?", Boolean.class, created.getId());
        final String type = jdbcTemplate.queryForObject(
                "SELECT type FROM car_models WHERE id = ?", String.class, created.getId());
        Assertions.assertEquals(brandId, persistedBrandId.longValue());
        Assertions.assertEquals("Civic", name);
        Assertions.assertFalse(validated);
        Assertions.assertEquals("SEDAN", type);
    }

    @Test
    void testFindByBrandIdOrderedReturnsValidatedFirstThenAlphabetical() {
        // 1. Arrange
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "zeta", true, Car.Type.SEDAN.name());
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Alpha", false, Car.Type.SUV.name());
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Beta", true, Car.Type.SEDAN.name());

        // 2. Act
        final List<CarModel> result = dao.findByBrandIdOrdered(brandId);

        // 3. Assert
        Assertions.assertEquals(3, result.size());
        Assertions.assertEquals("Beta", result.get(0).getName());
        Assertions.assertEquals("zeta", result.get(1).getName());
        Assertions.assertEquals("Alpha", result.get(2).getName());
    }

    @Test
    void testFindByBrandIdAndNameIgnoreCaseMatchesRegardlessOfCasing() {
        // 1. Arrange
        insertModel(brandId, "Civic", true);

        // 2. Act
        final Optional<CarModel> match = dao.findByBrandIdAndNameIgnoreCase(brandId, "CIVIC");

        // 3. Assert
        Assertions.assertEquals("Civic", match.orElseThrow().getName());
    }

    @Test
    void testFindByBrandIdAndNameIgnoreCaseIsEmptyForAModelOfAnotherBrand() {
        // 1. Arrange
        insertModel(otherBrandId, "Corolla", true);

        // 2. Act
        final Optional<CarModel> match = dao.findByBrandIdAndNameIgnoreCase(brandId, "Corolla");

        // 3. Assert
        Assertions.assertTrue(match.isEmpty());
    }

    @Test
    void testFindPageOfABrandHasOnlyItsValidatedModelsByName() {
        // 1. Arrange
        insertModel(brandId, "zeta", true);
        insertModel(brandId, "Beta", true);
        insertModel(brandId, "Alpha", false);
        insertModel(otherBrandId, "Corolla", true);

        // 2. Act
        final Page<CarModel> page = dao.findPage(brandId, true, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of("Beta", "zeta"), names(page));
        Assertions.assertEquals(2L, page.getTotalItems());
    }

    @Test
    void testFindPageOfABrandHasOnlyItsPendingModels() {
        // 1. Arrange
        insertModel(brandId, "Civic", true);
        insertModel(brandId, "Accord", false);
        insertModel(otherBrandId, "Yaris", false);

        // 2. Act
        final Page<CarModel> page = dao.findPage(brandId, false, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of("Accord"), names(page));
        Assertions.assertEquals(1L, page.getTotalItems());
    }

    @Test
    void testFindPageReturnsTheRowsAfterTheFirstPageAndTheWholeTotal() {
        // 1. Arrange
        insertModel(otherBrandId, "Agya", false);
        insertModel(brandId, "Pilot", false);
        insertModel(brandId, "Civic", false);
        insertModel(brandId, "Accord", false);
        insertModel(brandId, "CR-V", true);

        // 2. Act
        final Page<CarModel> page = dao.findPage(brandId, false, 1, 2);

        // 3. Assert
        Assertions.assertEquals(List.of("Pilot"), names(page));
        Assertions.assertEquals(3L, page.getTotalItems());
    }

    @Test
    void testFindPageLoadsTheBrandOfEachModel() {
        // 1. Arrange
        insertModel(brandId, "Civic", true);

        // 2. Act
        final Page<CarModel> page = dao.findPage(brandId, true, 0, 10);

        // 3. Assert
        Assertions.assertTrue(Hibernate.isInitialized(page.getContent().get(0).getBrand()));
    }

    @Test
    void testFindPagePastTheEndIsEmptyAndKeepsTheTotal() {
        // 1. Arrange
        insertModel(brandId, "Civic", true);

        // 2. Act
        final Page<CarModel> page = dao.findPage(brandId, true, 3, 10);

        // 3. Assert
        Assertions.assertTrue(page.getContent().isEmpty());
        Assertions.assertEquals(1L, page.getTotalItems());
    }

    @Test
    void testFindPageOfABrandWithoutModelsIsEmpty() {
        // 1. Arrange
        insertModel(otherBrandId, "Corolla", true);

        // 2. Act
        final Page<CarModel> page = dao.findPage(brandId, true, 0, 10);

        // 3. Assert
        Assertions.assertTrue(page.getContent().isEmpty());
        Assertions.assertEquals(0L, page.getTotalItems());
    }

    @Test
    void testDeleteByIdRemovesOnlyThatModel() {
        // 1. Arrange
        insertModel(brandId, "Civic", true);
        insertModel(brandId, "Accord", false);
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Accord");

        // 2. Act
        dao.deleteById(modelId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                List.of("Civic"), jdbcTemplate.queryForList("SELECT name FROM car_models", String.class));
    }

    @Test
    void testDeleteByIdRemovesAModelWhoseCarsWereCleared() {
        // 1. Arrange
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Civic", false, Car.Type.SEDAN.name());
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Civic");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "model-owner@test.com", "Owner", "Test");
        final long ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "model-owner@test.com");
        final OffsetDateTime now = OffsetDateTime.now();
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, model_id, transmission, powertrain, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                ownerId, "DDD444", modelId, "MANUAL", "GASOLINE", "active", now, now);
        final long carId = jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, "DDD444");
        em.find(Car.class, carId).setCarModel(null);

        // 2. Act
        dao.deleteById(modelId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM car_models WHERE id = ?", Integer.class, modelId));
    }

    @Test
    void testFindByIdForUpdateRereadsAModelAlreadyLoadedInMemory() {
        // 1. Arrange - the model is in the persistence context, then its row changes underneath
        final long modelId = loadedPendingModelId();
        jdbcTemplate.update("UPDATE car_models SET validated = TRUE WHERE id = ?", modelId);

        // 2. Act
        final CarModel locked = dao.findByIdForUpdate(modelId).orElseThrow();

        // 3. Assert
        Assertions.assertTrue(locked.isValidated());
    }

    @Test
    void testFindByIdForUpdateIsEmptyForAModelDeletedAfterItWasLoaded() {
        // 1. Arrange
        final long modelId = loadedPendingModelId();
        jdbcTemplate.update("DELETE FROM car_models WHERE id = ?", modelId);

        // 2. Act
        final Optional<CarModel> locked = dao.findByIdForUpdate(modelId);

        // 3. Assert
        Assertions.assertTrue(locked.isEmpty());
    }

    private long loadedPendingModelId() {
        insertModel(brandId, "Waiting", false);
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Waiting");
        em.find(CarModel.class, modelId);
        return modelId;
    }

    private void insertModel(final long brand, final String name, final boolean validated) {
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brand, name, validated, Car.Type.SEDAN.name());
    }

    private static List<String> names(final Page<CarModel> page) {
        return page.getContent().stream().map(CarModel::getName).toList();
    }
    @Test
    void testCountByBrandIdLeavesOutTheModelsOfOtherBrands() {
        // 1.Arrange
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, 'Civic', TRUE, 'SEDAN')", brandId);
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, 'Fit', FALSE, 'HATCHBACK')", brandId);
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, 'Yaris', TRUE, 'HATCHBACK')",
                otherBrandId);

        // 2.Act / 3.Assert
        Assertions.assertEquals(2, dao.countByBrandId(brandId));
    }
}
