package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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

    @Test
    void testSumCarFinishedBillableDaysAddsTheDaysOfTheFinishedReservationsOnly() {
        // 1. Arrange — April 1st to 3rd is three billable days
        insertReservation("finished", "100.00");
        insertReservation("finished", "100.00");
        insertReservation("accepted", "100.00");

        // 2. Act
        final long days = dao.sumCarFinishedBillableDays(ownerId, carId);

        // 3. Assert
        Assertions.assertEquals(6L, days);
    }

    @Test
    void testFindCarNextActiveReservationDateTakesTheEarliestLiveStartAfterTheDate() {
        // 1. Arrange
        final OffsetDateTime after = OffsetDateTime.parse("2026-05-01T00:00:00Z");
        insertReservationStartingAt("accepted", OffsetDateTime.parse("2026-04-01T10:00:00Z"));
        insertReservationStartingAt("pending", OffsetDateTime.parse("2026-05-02T10:00:00Z"));
        insertReservationStartingAt("started", OffsetDateTime.parse("2026-05-20T10:00:00Z"));
        insertReservationStartingAt("accepted", OffsetDateTime.parse("2026-05-10T10:00:00Z"));

        // 2. Act
        final Optional<OffsetDateTime> next = dao.findCarNextActiveReservationDate(ownerId, carId, after);

        // 3. Assert
        Assertions.assertEquals(
                Optional.of(Instant.parse("2026-05-10T10:00:00Z")), next.map(OffsetDateTime::toInstant));
    }

    @Test
    void testCountCarReservationsCreatedBetweenIncludesTheStartAndLeavesOutTheEnd() {
        // 1. Arrange
        final OffsetDateTime from = OffsetDateTime.parse("2026-05-01T00:00:00Z");
        final OffsetDateTime until = OffsetDateTime.parse("2026-06-01T00:00:00Z");
        insertReservationCreatedAt(from);
        insertReservationCreatedAt(until.minusSeconds(1));
        insertReservationCreatedAt(until);
        insertReservationCreatedAt(from.minusSeconds(1));

        // 2. Act
        final long count = dao.countCarReservationsCreatedBetween(ownerId, carId, from, until);

        // 3. Assert
        Assertions.assertEquals(2L, count);
    }

    private void insertReservationStartingAt(final String statusLower, final OffsetDateTime start) {
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, "
                        + "total_price, created_at, updated_at) VALUES (?, ?, ?, ?, ?, 100.00, ?, ?)",
                riderId, carId, start, start.plusDays(1), statusLower, start, start);
    }

    private void insertReservationCreatedAt(final OffsetDateTime createdAt) {
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, "
                        + "total_price, created_at, updated_at) VALUES (?, ?, ?, ?, 'accepted', 100.00, ?, ?)",
                riderId, carId, createdAt.plusDays(1), createdAt.plusDays(2), createdAt, createdAt);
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
