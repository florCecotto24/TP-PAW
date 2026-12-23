package ar.edu.itba.paw.webapp.integration;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/**
 * Named {@code *IT} so Surefire skips it. Run it with:
 * <pre>mvn test -pl webapp -am -Dtest=ReservationStatusPostgresIT -Dsurefire.failIfNoSpecifiedTests=false</pre>
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = PostgresCarSearchTestConfig.class)
@Transactional
@EnabledIf("dockerAvailable")
class ReservationStatusPostgresIT {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    static boolean dockerAvailable() {
        return DockerClientFactory.instance().isDockerAvailable();
    }

    @ParameterizedTest
    @EnumSource(Reservation.Status.class)
    void testMigratedSchemaTakesEveryStatusOfTheEnum(final Reservation.Status status) {
        // 1.Arrange
        final Long userId = jdbcTemplate.queryForObject(
                "INSERT INTO users (email, forename, surname, member_since)"
                        + " VALUES ('status@test.com', 'Test', 'User', CURRENT_DATE) RETURNING id", Long.class);
        final Long carId = jdbcTemplate.queryForObject(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, created_at, updated_at)"
                        + " VALUES (?, 'STA001', 'MANUAL', 'GASOLINE', NOW(), NOW()) RETURNING id", Long.class, userId);
        final OffsetDateTime start = OffsetDateTime.parse("2026-07-01T13:00:00Z");

        // 2.Act
        final String stored = jdbcTemplate.queryForObject(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, total_price,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, 1, ?, ?) RETURNING status",
                String.class, userId, carId, start, start.plusDays(2), status.dbValue(), start, start);

        // 3.Assert
        Assertions.assertEquals(status.dbValue(), stored);
    }
}
