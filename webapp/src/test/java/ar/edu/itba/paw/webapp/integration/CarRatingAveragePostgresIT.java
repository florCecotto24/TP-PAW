package ar.edu.itba.paw.webapp.integration;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StreamUtils;
import org.testcontainers.DockerClientFactory;

/**
 * Named {@code *IT} so Surefire skips it. Run it with:
 * <pre>mvn test -pl webapp -am -Dtest=CarRatingAveragePostgresIT -Dsurefire.failIfNoSpecifiedTests=false</pre>
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = PostgresCarSearchTestConfig.class)
@Transactional
@EnabledIf("dockerAvailable")
class CarRatingAveragePostgresIT {

    private static final String MIGRATION = "db/migration/V74__cars_rating_from_riders_only.sql";
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-07-01T13:00:00Z");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    static boolean dockerAvailable() {
        return DockerClientFactory.instance().isDockerAvailable();
    }

    @Test
    void testAnAverageThatCountedTheOwnersReviewIsRecomputedFromTheRiders() throws IOException {
        // 1.Arrange
        final long userId = insertUser();
        final long carId = insertCar(userId, new BigDecimal("4.50"));
        final long reservationId = insertReservation(userId, carId);
        insertReview(reservationId, carId, true, 4);
        insertReview(reservationId, carId, false, 5);

        // 2.Act
        runMigration();

        // 3.Assert
        Assertions.assertEquals(new BigDecimal("4.00"), ratingOf(carId));
    }

    @Test
    void testACarNoRiderRatedIsLeftWithoutAnAverage() throws IOException {
        // 1.Arrange
        final long userId = insertUser();
        final long carId = insertCar(userId, new BigDecimal("5.00"));
        insertReview(insertReservation(userId, carId), carId, false, 5);

        // 2.Act
        runMigration();

        // 3.Assert
        Assertions.assertNull(ratingOf(carId));
    }

    @Test
    void testARightAverageDoesNotChangeTheVersionOfTheCar() throws IOException {
        // 1.Arrange
        final long userId = insertUser();
        final long carId = insertCar(userId, new BigDecimal("4.00"));
        insertReview(insertReservation(userId, carId), carId, true, 4);

        // 2.Act
        runMigration();

        // 3.Assert
        Assertions.assertEquals(0L,
                jdbcTemplate.queryForObject("SELECT version FROM cars WHERE id = ?", Long.class, carId));
    }

    private void runMigration() throws IOException {
        jdbcTemplate.execute(StreamUtils.copyToString(
                new ClassPathResource(MIGRATION).getInputStream(), StandardCharsets.UTF_8));
    }

    private long insertUser() {
        return jdbcTemplate.queryForObject(
                "INSERT INTO users (email, forename, surname, member_since)"
                        + " VALUES ('rating@test.com', 'Test', 'User', CURRENT_DATE) RETURNING id", Long.class);
    }

    private long insertCar(final long ownerId, final BigDecimal ratingAverage) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, rating_avg, created_at, updated_at)"
                        + " VALUES (?, 'RAT001', 'MANUAL', 'GASOLINE', ?, NOW(), NOW()) RETURNING id",
                Long.class, ownerId, ratingAverage);
    }

    private long insertReservation(final long riderId, final long carId) {
        return jdbcTemplate.queryForObject(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, total_price,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, 'finished', 1, ?, ?) RETURNING id",
                Long.class, riderId, carId, START, START.plusDays(2), START, START);
    }

    private void insertReview(
            final long reservationId, final long carId, final boolean madeByRider, final int rating) {
        jdbcTemplate.update(
                "INSERT INTO reviews (reservation_id, made_by_rider, car_id, created_at, rating)"
                        + " VALUES (?, ?, ?, ?, ?)",
                reservationId, madeByRider, carId, START.plusDays(3), rating);
    }

    private BigDecimal ratingOf(final long carId) {
        return jdbcTemplate.queryForObject("SELECT rating_avg FROM cars WHERE id = ?", BigDecimal.class, carId);
    }
}
