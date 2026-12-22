package ar.edu.itba.paw.persistence.car;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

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
    void testFindByBrandIdAndNameIgnoreCaseMatchesScopedToBrand() {
        // 1. Arrange
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Civic", true, Car.Type.SEDAN.name());
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                otherBrandId, "Corolla", true, Car.Type.SEDAN.name());

        // 2. Act
        final Optional<CarModel> match = dao.findByBrandIdAndNameIgnoreCase(brandId, "CIVIC");
        final Optional<CarModel> wrongBrand = dao.findByBrandIdAndNameIgnoreCase(brandId, "Corolla");

        // 3. Assert
        Assertions.assertTrue(match.isPresent());
        Assertions.assertEquals("Civic", match.get().getName());
        Assertions.assertTrue(wrongBrand.isEmpty());
    }

    @Test
    void testFindPendingPageUsesNativeLimitAndPreservesOrder() {
        // 1. Arrange — three pending models across brands; one validated must be excluded.
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                otherBrandId, "Yaris", false, Car.Type.HATCHBACK.name());
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Civic", false, Car.Type.SEDAN.name());
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Accord", false, Car.Type.SEDAN.name());
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "CR-V", true, Car.Type.SUV.name());

        // 2. Act
        final Page<CarModel> first = dao.findPendingPage(0, 2);
        final Page<CarModel> second = dao.findPendingPage(1, 2);

        // 3. Assert — brand_id ASC, LOWER(name) ASC; validated excluded from total.
        Assertions.assertEquals(3L, first.getTotalItems());
        Assertions.assertEquals(2, first.getContent().size());
        Assertions.assertEquals("Accord", first.getContent().get(0).getName());
        Assertions.assertEquals("Civic", first.getContent().get(1).getName());
        Assertions.assertNotNull(first.getContent().get(0).getBrand());
        Assertions.assertEquals(1, second.getContent().size());
        Assertions.assertEquals("Yaris", second.getContent().get(0).getName());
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

}
