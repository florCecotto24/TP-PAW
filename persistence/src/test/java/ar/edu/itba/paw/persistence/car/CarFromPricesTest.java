package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class CarFromPricesTest extends DaoIntegrationTestSupport {

    @PersistenceContext
    private EntityManager em;

    private long carId;

    @BeforeEach
    void seedCar() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "price-owner@test.com", "Owner", "Test");
        final long ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "price-owner@test.com");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, ?, 'MANUAL', 'GASOLINE')",
                ownerId, "PRC01");
        carId = jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, "PRC01");
    }

    @Test
    void testTheFromPriceIgnoresACheaperPeriodThatEndedYesterday() {
        // 1. Arrange
        final LocalDate today = LocalDate.of(2026, 8, 10);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 9), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 31), new BigDecimal("90.00"), "offered", t);

        // 2. Act
        final Map<Long, BigDecimal> prices = CarFromPrices.byCarIds(em, List.of(carId), today);

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("90.00")), prices);
    }

    @Test
    void testTheFromPriceIgnoresACheaperPeriodCoveredByNewerOnes() {
        // 1. Arrange — no single newer row covers the cheap one, the two together do.
        final LocalDate today = LocalDate.of(2026, 8, 1);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 10), new BigDecimal("90.00"), "offered",
                t.plusDays(1));
        insertAvailability(LocalDate.of(2026, 8, 11), LocalDate.of(2026, 8, 20), new BigDecimal("95.00"), "offered",
                t.plusDays(2));

        // 2. Act
        final Map<Long, BigDecimal> prices = CarFromPrices.byCarIds(em, List.of(carId), today);

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("90.00")), prices);
    }

    @Test
    void testTheFromPriceIgnoresAPeriodWhoseUncoveredDaysArePast() {
        // 1. Arrange — the newer row leaves August 1 to 4 to the cheap one, all of them before today.
        final LocalDate today = LocalDate.of(2026, 8, 7);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("90.00"), "offered",
                t.plusDays(1));

        // 2. Act
        final Map<Long, BigDecimal> prices = CarFromPrices.byCarIds(em, List.of(carId), today);

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("90.00")), prices);
    }

    @Test
    void testTheFromPriceKeepsAPeriodThatDecidesOnlyTheDayBetweenNewerOnes() {
        // 1. Arrange — August 11 is the only day left to the cheap row.
        final LocalDate today = LocalDate.of(2026, 8, 7);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 10), new BigDecimal("90.00"), "offered",
                t.plusDays(1));
        insertAvailability(LocalDate.of(2026, 8, 12), LocalDate.of(2026, 8, 20), new BigDecimal("90.00"), "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Map<Long, BigDecimal> prices = CarFromPrices.byCarIds(em, List.of(carId), today);

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("20.00")), prices);
    }

    @Test
    void testTheFromPriceBreaksACreationTieByTheHighestId() {
        // 1. Arrange
        final LocalDate today = LocalDate.of(2026, 8, 1);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 20), new BigDecimal("90.00"), "offered", t);

        // 2. Act
        final Map<Long, BigDecimal> prices = CarFromPrices.byCarIds(em, List.of(carId), today);

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("90.00")), prices);
    }

    @Test
    void testTheFromPriceOmitsACarWhosePeriodWasWithdrawn() {
        // 1. Arrange
        final LocalDate today = LocalDate.of(2026, 8, 1);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Map<Long, BigDecimal> prices = CarFromPrices.byCarIds(em, List.of(carId), today);

        // 3. Assert
        Assertions.assertTrue(prices.isEmpty());
    }

    private void insertAvailability(
            final LocalDate start, final LocalDate end, final BigDecimal dayPrice,
            final String kind, final OffsetDateTime createdAt) {
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, day_price, "
                        + "start_point_street, check_in_time, check_out_time, kind, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                carId, start, end, dayPrice,
                "Belgrano", LocalTime.of(10, 0), LocalTime.of(18, 0), kind, createdAt, createdAt);
    }
}
