package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

/** The figures of one car for its owner. */
class ReservationCarStatsJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private ReservationCarStatsDao dao;

    private long ownerId;
    private long riderId;
    private long carId;

    @BeforeEach
    void seedCar() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "owner-stats@test.com", "Owner", "Test");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "rider-stats@test.com", "Rider", "Test");
        ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "owner-stats@test.com");
        riderId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "rider-stats@test.com");
        final OffsetDateTime now = OffsetDateTime.parse("2026-03-01T12:00:00Z");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                ownerId, "STA001", "MANUAL", "GASOLINE", "active", now, now);
        carId = jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, "STA001");
    }

    @Test
    void testSumCarRevenueByStatusesAddsOnlyTheGivenStatuses() {
        // 1. Arrange
        insertReservation("accepted", "100.25");
        insertReservation("finished", "200.50");
        insertReservation("cancelled_by_rider", "999.00");

        // 2. Act
        final BigDecimal sum = dao.sumCarRevenueByStatuses(
                ownerId, carId, List.of(Reservation.Status.ACCEPTED, Reservation.Status.FINISHED));

        // 3. Assert
        Assertions.assertEquals(0, new BigDecimal("300.75").compareTo(sum));
    }

    @Test
    void testSumCarRevenueByStatusesIsZeroWithoutMatchingReservations() {
        // 1. Arrange
        insertReservation("cancelled_by_rider", "999.00");

        // 2. Act
        final BigDecimal sum = dao.sumCarRevenueByStatuses(ownerId, carId, List.of(Reservation.Status.ACCEPTED));

        // 3. Assert
        Assertions.assertEquals(0, BigDecimal.ZERO.compareTo(sum));
    }

    @Test
    void testCountCarReservationsByStatusCountsEachStatusApart() {
        // 1. Arrange
        insertReservation("accepted", "100.00");
        insertReservation("accepted", "100.00");
        insertReservation("cancelled_by_rider", "100.00");

        // 2. Act
        final Map<Reservation.Status, Long> counts = dao.countCarReservationsByStatus(ownerId, carId);

        // 3. Assert
        Assertions.assertEquals(
                Map.of(Reservation.Status.ACCEPTED, 2L, Reservation.Status.CANCELLED_BY_RIDER, 1L), counts);
    }

    private void insertReservation(final String statusLower, final String totalPrice) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, "
                        + "total_price, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                riderId, carId,
                LocalDate.of(2026, 4, 1).atStartOfDay(),
                LocalDate.of(2026, 4, 3).atStartOfDay(),
                statusLower, new BigDecimal(totalPrice), now, now);
    }
}
