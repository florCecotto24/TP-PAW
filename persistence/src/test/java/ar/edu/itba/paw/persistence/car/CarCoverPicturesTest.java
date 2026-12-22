package ar.edu.itba.paw.persistence.car;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class CarCoverPicturesTest extends DaoIntegrationTestSupport {

    @PersistenceContext
    private EntityManager em;

    private long ownerId;

    @BeforeEach
    void seedOwner() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "cover-owner@test.com", "Owner", "Test");
        ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "cover-owner@test.com");
    }

    @Test
    void testTheCoverIsThePictureWithTheLowestDisplayOrder() {
        // 1. Arrange
        final long carId = insertCar("CVR01");
        insertPicture(carId, 2);
        final long first = insertPicture(carId, 1);

        // 2. Act
        final Map<Long, Long> covers = CarCoverPictures.byCarIds(em, List.of(carId));

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, first), covers);
    }

    @Test
    void testACarWithoutPicturesIsLeftOut() {
        // 1. Arrange
        final long carId = insertCar("CVR02");

        // 2. Act
        final Map<Long, Long> covers = CarCoverPictures.byCarIds(em, List.of(carId));

        // 3. Assert
        Assertions.assertTrue(covers.isEmpty());
    }

    private long insertCar(final String plate) {
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, ?, 'manual', 'gasoline')",
                ownerId, plate);
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private long insertPicture(final long carId, final int displayOrder) {
        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES (?, 'image/jpeg', ?)",
                "cover-" + displayOrder + ".jpg", new byte[] {1, 2, 3});
        final long imageId = jdbcTemplate.queryForObject("SELECT MAX(id) FROM images", Long.class);
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO car_pictures (car_id, image_id, display_order, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?)",
                carId, imageId, displayOrder, now, now);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM car_pictures WHERE image_id = ?", Long.class, imageId);
    }
}
