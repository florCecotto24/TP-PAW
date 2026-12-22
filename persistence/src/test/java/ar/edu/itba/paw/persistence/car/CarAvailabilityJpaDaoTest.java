package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.PersistenceUnitUtil;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.car.CarAvailabilityDao;
import ar.edu.itba.paw.persistence.config.TestClock;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

/** Layered availability rows with kind and most-recent-wins lookup. */
class CarAvailabilityJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private CarAvailabilityDao dao;

    @Autowired
    private TestClock clock;

    @PersistenceContext
    private EntityManager em;

    private long carId;

    @BeforeEach
    void seedCar() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "la-owner@test.com", "Owner", "Test");
        final long ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "la-owner@test.com");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, ?, ?, ?)",
                ownerId, "AVL01", "MANUAL", "GASOLINE");
        this.carId = jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, "AVL01");
    }

    @AfterEach
    void restoreClock() {
        clock.useSystemTime();
    }

    private long insertAvailability(
            final LocalDate start, final LocalDate end, final BigDecimal dayPrice,
            final String kind, final OffsetDateTime createdAt) {
        return insertAvailability(start, end, dayPrice, kind, createdAt, null);
    }

    private long insertAvailability(
            final LocalDate start, final LocalDate end, final BigDecimal dayPrice,
            final String kind, final OffsetDateTime createdAt, final Long neighborhoodId) {
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, day_price, "
                        + "start_point_street, neighborhood_id, check_in_time, check_out_time, kind, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                carId, start, end, dayPrice,
                "Belgrano", neighborhoodId, LocalTime.of(10, 0), LocalTime.of(18, 0), kind, createdAt, createdAt);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM car_availability WHERE car_id = ? AND start_date = ? AND end_date = ? AND created_at = ?",
                Long.class, carId, start, end, createdAt);
    }

    @Test
    void testUpdateChangesTheRowInPlace() {
        // 1. Arrange
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        final long id = insertAvailability(
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 10), new BigDecimal("100.00"), "offered", createdAt);

        // 2. Act
        dao.update(id, LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 12), new BigDecimal("130.00"),
                "Palermo", "123", null, LocalTime.of(9, 0), LocalTime.of(19, 0));
        em.flush();

        // 3. Assert - the only row of the car, with the same id and createdAt, which decides its precedence
        final Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT id, day_price, CAST(start_date AS VARCHAR(10)) AS first_day,"
                        + " CAST(end_date AS VARCHAR(10)) AS last_day FROM car_availability WHERE car_id = ?", carId);
        Assertions.assertEquals(id, ((Number) row.get("id")).longValue());
        Assertions.assertEquals(0, new BigDecimal("130.00").compareTo((BigDecimal) row.get("day_price")));
        Assertions.assertEquals("2026-09-02", row.get("first_day"));
        Assertions.assertEquals("2026-09-12", row.get("last_day"));
        Assertions.assertEquals(createdAt.toInstant(), jdbcTemplate.queryForObject(
                "SELECT created_at FROM car_availability WHERE id = ?", OffsetDateTime.class, id).toInstant());
    }

    @Test
    void testUpdateIsEmptyWhenTheRowDoesNotExist() {
        // 1. Arrange - no rows

        // 2. Act
        final Optional<CarAvailability> updated = dao.update(
                999_999L, LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 12), new BigDecimal("130.00"),
                "Palermo", "123", null, LocalTime.of(9, 0), LocalTime.of(19, 0));

        // 3. Assert
        Assertions.assertTrue(updated.isEmpty());
    }

    @Test
    void testFindEffectiveForDayPicksTheMostRecentRowOfADayTwoRowsCover() {
        // 1. Arrange
        insertLayer(1, 10, "offered", 0);
        final long newer = insertLayer(2, 9, "offered", 1);

        // 2. Act
        final Optional<CarAvailability> winner = dao.findEffectiveForDayByCar(carId, sep(5));

        // 3. Assert
        Assertions.assertEquals(newer, winner.orElseThrow().getId());
    }

    @Test
    void testFindEffectiveForDayPicksTheOlderRowOfADayTheNewerOneDoesNotCover() {
        // 1. Arrange
        final long older = insertLayer(1, 10, "offered", 0);
        insertLayer(2, 9, "offered", 1);

        // 2. Act
        final Optional<CarAvailability> winner = dao.findEffectiveForDayByCar(carId, sep(1));

        // 3. Assert
        Assertions.assertEquals(older, winner.orElseThrow().getId());
    }

    @Test
    void testFindEffectiveForDayReturnsWithdrawnRowWhenItIsTheMostRecent() {
        // 1. Arrange — offered (older) then withdrawn (newer) for the same day.
        final OffsetDateTime t1 = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        final OffsetDateTime t2 = OffsetDateTime.parse("2026-07-05T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 5),
                new BigDecimal("100.00"), "offered", t1);
        final long withdrawnId = insertAvailability(
                LocalDate.of(2026, 9, 3), LocalDate.of(2026, 9, 3),
                new BigDecimal("100.00"), "withdrawn", t2);

        // 2. Act
        final Optional<CarAvailability> winner = dao.findEffectiveForDayByCar(carId, LocalDate.of(2026, 9, 3));

        // 3. Assert
        Assertions.assertTrue(winner.isPresent());
        Assertions.assertEquals(withdrawnId, winner.get().getId());
        Assertions.assertEquals(CarAvailability.Kind.WITHDRAWN, winner.get().getKind());
    }

    @Test
    void testFindEffectiveForDayReturnsEmptyWhenNoRowCoversTheDay() {
        // 1. Arrange
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 5),
                new BigDecimal("100.00"), "offered", t);

        // 2. Act
        final Optional<CarAvailability> winner = dao.findEffectiveForDayByCar(carId, LocalDate.of(2026, 10, 6));

        // 3. Assert
        Assertions.assertTrue(winner.isEmpty());
    }

    @Test
    void testFindByIdReturnsRowWhenPresent() {
        // 1. Arrange
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        final long id = insertAvailability(
                LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 5),
                new BigDecimal("100.00"), "offered", t);

        // 2. Act
        final Optional<CarAvailability> result = dao.findById(id);

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertEquals(id, result.get().getId());
    }

    @Test
    void testFindByIdReturnsEmptyWhenAbsent() {
        // 1. Arrange — no rows.

        // 2. Act
        final Optional<CarAvailability> result = dao.findById(999_999L);

        // 3. Assert
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    void testFindOverlappingRangeReturnsAllRowsTouchingTheWindowOrderedByCreatedAtDesc() {
        // 1. Arrange — three rows: one before, one inside, one withdrawn inside.
        final OffsetDateTime t1 = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        final OffsetDateTime t2 = OffsetDateTime.parse("2026-07-02T10:00:00Z");
        final OffsetDateTime t3 = OffsetDateTime.parse("2026-07-03T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30),
                new BigDecimal("90.00"), "offered", t1);
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31),
                new BigDecimal("110.00"), "offered", t2);
        insertAvailability(LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 12),
                new BigDecimal("110.00"), "withdrawn", t3);

        // 2. Act
        final List<CarAvailability> result =
                dao.findOverlappingRangeByCar(carId, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31));

        // 3. Assert — only the two August rows match, newest first.
        Assertions.assertEquals(2, result.size());
        Assertions.assertEquals(CarAvailability.Kind.WITHDRAWN, result.get(0).getKind());
        Assertions.assertEquals(CarAvailability.Kind.OFFERED, result.get(1).getKind());
    }

    @Test
    void testCreateFullForCarPersistsTheRow() {
        // 1. Arrange — no extra setup beyond @BeforeEach.

        // 2. Act
        final CarAvailability created = dao.createFullForCar(
                carId,
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 5),
                new BigDecimal("120.00"),
                "Belgrano",
                null,
                null,
                LocalTime.of(10, 0),
                LocalTime.of(18, 0),
                CarAvailability.Kind.OFFERED);
        em.flush();

        // 3. Assert
        final Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT car_id, day_price, kind, CAST(start_date AS VARCHAR(10)) AS first_day,"
                        + " CAST(end_date AS VARCHAR(10)) AS last_day FROM car_availability WHERE id = ?",
                created.getId());
        Assertions.assertEquals(carId, ((Number) row.get("car_id")).longValue());
        Assertions.assertEquals(new BigDecimal("120.00"), row.get("day_price"));
        Assertions.assertEquals("offered", row.get("kind"));
        Assertions.assertEquals("2026-11-01", row.get("first_day"));
        Assertions.assertEquals("2026-11-05", row.get("last_day"));
    }

    @Test
    void testFindMinOfferedDayPriceIgnoresACheaperPeriodThatEndedYesterday() {
        // 1. Arrange
        clock.fixAt(Instant.parse("2026-08-10T15:00:00Z"));
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 9), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 31), new BigDecimal("90.00"), "offered", t);

        // 2. Act
        final Map<Long, BigDecimal> prices = dao.findMinOfferedDayPriceByCarIds(List.of(carId));

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("90.00")), prices);
    }

    @Test
    void testFindMinOfferedDayPriceReadsTodayInTheWallZone() {
        // 1. Arrange — already September in UTC, still August 31 in the wall zone.
        clock.fixAt(Instant.parse("2026-09-01T02:00:00Z"));
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), new BigDecimal("20.00"), "offered",
                OffsetDateTime.parse("2026-07-01T10:00:00Z"));

        // 2. Act
        final Map<Long, BigDecimal> prices = dao.findMinOfferedDayPriceByCarIds(List.of(carId));

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("20.00")), prices);
    }

    @Test
    void testFindMinOfferedDayPriceIgnoresACheaperPeriodCoveredByNewerOnes() {
        // 1. Arrange — no single newer row covers the cheap one, the two together do.
        clock.fixAt(Instant.parse("2026-08-01T15:00:00Z"));
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 10), new BigDecimal("90.00"), "offered",
                t.plusDays(1));
        insertAvailability(LocalDate.of(2026, 8, 11), LocalDate.of(2026, 8, 20), new BigDecimal("95.00"), "offered",
                t.plusDays(2));

        // 2. Act
        final Map<Long, BigDecimal> prices = dao.findMinOfferedDayPriceByCarIds(List.of(carId));

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("90.00")), prices);
    }

    @Test
    void testFindMinOfferedDayPriceIgnoresAPeriodWhoseUncoveredDaysArePast() {
        // 1. Arrange — the newer row leaves August 1 to 4 to the cheap one, all of them before today.
        clock.fixAt(Instant.parse("2026-08-07T15:00:00Z"));
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("90.00"), "offered",
                t.plusDays(1));

        // 2. Act
        final Map<Long, BigDecimal> prices = dao.findMinOfferedDayPriceByCarIds(List.of(carId));

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("90.00")), prices);
    }

    @Test
    void testFindMinOfferedDayPriceKeepsAPeriodThatDecidesOnlyTheDayBetweenNewerOnes() {
        // 1. Arrange — August 11 is the only day left to the cheap row.
        clock.fixAt(Instant.parse("2026-08-07T15:00:00Z"));
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 10), new BigDecimal("90.00"), "offered",
                t.plusDays(1));
        insertAvailability(LocalDate.of(2026, 8, 12), LocalDate.of(2026, 8, 20), new BigDecimal("90.00"), "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Map<Long, BigDecimal> prices = dao.findMinOfferedDayPriceByCarIds(List.of(carId));

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("20.00")), prices);
    }

    @Test
    void testFindMinOfferedDayPriceBreaksACreationTieByTheHighestId() {
        // 1. Arrange
        clock.fixAt(Instant.parse("2026-08-01T15:00:00Z"));
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 20), new BigDecimal("90.00"), "offered", t);

        // 2. Act
        final Map<Long, BigDecimal> prices = dao.findMinOfferedDayPriceByCarIds(List.of(carId));

        // 3. Assert
        Assertions.assertEquals(Map.of(carId, new BigDecimal("90.00")), prices);
    }

    @Test
    void testFindMinOfferedDayPriceOmitsACarWhosePeriodWasWithdrawn() {
        // 1. Arrange
        clock.fixAt(Instant.parse("2026-08-01T15:00:00Z"));
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "offered", t);
        insertAvailability(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 20), new BigDecimal("20.00"), "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Map<Long, BigDecimal> prices = dao.findMinOfferedDayPriceByCarIds(List.of(carId));

        // 3. Assert
        Assertions.assertTrue(prices.isEmpty());
    }

    @Test
    void testFindOverlappingRangeEagerLoadsNeighborhood() {
        // 1. Arrange
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31),
                new BigDecimal("110.00"), "offered", t, 22L);
        em.flush();
        em.clear();

        // 2. Act
        final List<CarAvailability> result =
                dao.findOverlappingRangeByCar(carId, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31));

        // 3. Assert
        Assertions.assertEquals(1, result.size());
        final PersistenceUnitUtil persistenceUnitUtil = em.getEntityManagerFactory().getPersistenceUnitUtil();
        Assertions.assertTrue(persistenceUnitUtil.isLoaded(result.get(0), "neighborhood"));
        Assertions.assertEquals("Palermo", result.get(0).getNeighborhood().getName());
    }

    @Test
    void testFindByCarIdsEndingOnOrAfterEagerLoadsNeighborhood() {
        // 1. Arrange
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertAvailability(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31),
                new BigDecimal("110.00"), "offered", t, 5L);
        em.flush();
        em.clear();

        // 2. Act
        final List<CarAvailability> result =
                dao.findByCarIdsEndingOnOrAfter(List.of(carId), LocalDate.of(2026, 8, 1));

        // 3. Assert
        Assertions.assertEquals(1, result.size());
        final PersistenceUnitUtil persistenceUnitUtil = em.getEntityManagerFactory().getPersistenceUnitUtil();
        Assertions.assertTrue(persistenceUnitUtil.isLoaded(result.get(0), "neighborhood"));
        Assertions.assertEquals("Belgrano", result.get(0).getNeighborhood().getName());
    }

    @Test
    void testTheRowsOfACarComeWithItsModelLoaded() {
        // 1. Arrange - who computes the bookable days reads the model of every row
        insertAvailability(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 10), new BigDecimal("100.00"), "offered", FIRST);

        // 2. Act
        final CarAvailability row = dao.findByCarId(carId).get(0);

        // 3. Assert
        assertTheModelIsLoaded(row);
    }

    @Test
    void testTheRowsOfABatchOfCarsComeWithTheirModelLoaded() {
        // 1. Arrange - who computes the bookable days reads the model of every row
        insertAvailability(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 10), new BigDecimal("100.00"), "offered", FIRST);

        // 2. Act
        final CarAvailability row =
                dao.findByCarIdsEndingOnOrAfter(List.of(carId), LocalDate.of(2026, 8, 1)).get(0);

        // 3. Assert
        assertTheModelIsLoaded(row);
    }

    private void assertTheModelIsLoaded(final CarAvailability row) {
        final PersistenceUnitUtil util = em.getEntityManagerFactory().getPersistenceUnitUtil();
        Assertions.assertTrue(util.isLoaded(row, "car"));
        Assertions.assertTrue(util.isLoaded(row.getCar(), "carModel"));
    }

    private static final OffsetDateTime FIRST = OffsetDateTime.parse("2026-07-01T10:00:00Z");

    private static LocalDate sep(final int day) {
        return LocalDate.of(2026, 9, day);
    }

    /** A row of September, created {@code order} minutes after the first one. */
    private long insertLayer(final int fromDay, final int toDay, final String kind, final int order) {
        return insertAvailability(
                sep(fromDay), sep(toDay), new BigDecimal("100.00"), kind, FIRST.plusMinutes(order));
    }

    private List<Long> currentIds(final LocalDate from, final LocalDate until) {
        return dao.findCurrentByCar(carId, from, until, 0, 10).getContent().stream()
                .map(CarAvailability::getId)
                .toList();
    }

    @Test
    void testFindCurrentLeavesOutARowANewerOneCoversEntirely() {
        // 1. Arrange
        insertLayer(5, 10, "offered", 0);
        final long newer = insertLayer(1, 20, "offered", 1);

        // 2. Act
        final List<Long> ids = currentIds(null, null);

        // 3. Assert
        Assertions.assertEquals(List.of(newer), ids);
    }

    @Test
    void testFindCurrentLeavesOutARowTwoNewerOnesCoverTogether() {
        // 1. Arrange - days 1 to 5 and 6 to 10 leave nothing of 1 to 10
        insertLayer(1, 10, "offered", 0);
        final long firstHalf = insertLayer(1, 5, "offered", 1);
        final long secondHalf = insertLayer(6, 10, "offered", 2);

        // 2. Act
        final List<Long> ids = currentIds(null, null);

        // 3. Assert
        Assertions.assertEquals(List.of(firstHalf, secondHalf), ids);
    }

    @Test
    void testFindCurrentKeepsARowThatOnlyDecidesADayInTheMiddle() {
        // 1. Arrange - only day 6 is left
        final long older = insertLayer(1, 10, "offered", 0);
        insertLayer(1, 5, "withdrawn", 1);
        insertLayer(7, 10, "withdrawn", 2);

        // 2. Act
        final List<Long> ids = currentIds(null, null);

        // 3. Assert
        Assertions.assertEquals(List.of(older), ids);
    }

    @Test
    void testFindCurrentKeepsARowThatOnlyDecidesItsLastDay() {
        // 1. Arrange
        final long older = insertLayer(1, 10, "offered", 0);
        insertLayer(1, 9, "withdrawn", 1);

        // 2. Act
        final List<Long> ids = currentIds(null, null);

        // 3. Assert
        Assertions.assertEquals(List.of(older), ids);
    }

    @Test
    void testFindCurrentIgnoresAnOlderRowThatCoversIt() {
        // 1. Arrange
        insertLayer(1, 20, "withdrawn", 0);
        final long newer = insertLayer(5, 10, "offered", 1);

        // 2. Act
        final List<Long> ids = currentIds(null, null);

        // 3. Assert
        Assertions.assertEquals(List.of(newer), ids);
    }

    @Test
    void testFindCurrentBreaksATieOfCreatedAtById() {
        // 1. Arrange - same instant: the higher id is the newer row
        insertLayer(5, 10, "offered", 0);
        final long higherId = insertLayer(1, 20, "offered", 0);

        // 2. Act
        final List<Long> ids = currentIds(null, null);

        // 3. Assert
        Assertions.assertEquals(List.of(higherId), ids);
    }

    @Test
    void testFindCurrentKeepsOnlyTheRowsThatTouchTheRange() {
        // 1. Arrange
        insertLayer(1, 5, "offered", 0);
        final long endsInside = insertLayer(6, 10, "offered", 1);
        final long startsInside = insertLayer(15, 20, "offered", 2);
        insertLayer(21, 25, "offered", 3);

        // 2. Act
        final List<Long> ids = currentIds(sep(10), sep(15));

        // 3. Assert
        Assertions.assertEquals(List.of(endsInside, startsInside), ids);
    }

    @Test
    void testFindCurrentPaginatesByStartDateAndCountsEveryRow() {
        // 1. Arrange - inserted out of order, with a withdrawn row that is not listed
        final long last = insertLayer(20, 22, "offered", 0);
        insertLayer(1, 3, "offered", 1);
        insertLayer(10, 12, "offered", 2);
        insertLayer(25, 26, "withdrawn", 3);

        // 2. Act
        final Page<CarAvailability> secondPage = dao.findCurrentByCar(carId, null, null, 1, 2);

        // 3. Assert
        Assertions.assertEquals(3, secondPage.getTotalItems());
        Assertions.assertEquals(List.of(last),
                secondPage.getContent().stream().map(CarAvailability::getId).toList());
    }

    @Test
    void testFindCurrentByIdReturnsARowThatStillDecidesADay() {
        // 1. Arrange
        final long id = insertLayer(1, 10, "offered", 0);
        insertLayer(1, 5, "withdrawn", 1);

        // 2. Act
        final Optional<CarAvailability> row = dao.findCurrentById(carId, id);

        // 3. Assert
        Assertions.assertEquals(id, row.orElseThrow().getId());
    }

    @Test
    void testFindCurrentByIdIsEmptyForACoveredRow() {
        // 1. Arrange
        final long id = insertLayer(1, 10, "offered", 0);
        insertLayer(1, 10, "withdrawn", 1);

        // 2. Act
        final Optional<CarAvailability> row = dao.findCurrentById(carId, id);

        // 3. Assert
        Assertions.assertTrue(row.isEmpty());
    }

    @Test
    void testFindCurrentByIdIsEmptyForAWithdrawnRow() {
        // 1. Arrange
        final long id = insertLayer(1, 10, "withdrawn", 0);

        // 2. Act
        final Optional<CarAvailability> row = dao.findCurrentById(carId, id);

        // 3. Assert
        Assertions.assertTrue(row.isEmpty());
    }

    @Test
    void testFindCurrentByIdIsEmptyForARowOfAnotherCar() {
        // 1. Arrange
        final long id = insertLayer(1, 10, "offered", 0);

        // 2. Act
        final Optional<CarAvailability> row = dao.findCurrentById(carId + 1, id);

        // 3. Assert
        Assertions.assertTrue(row.isEmpty());
    }

    @Test
    void testReloadCurrentByIdReadsWhatTheDatabaseHasNow() {
        // 1. Arrange - the row is already in the persistence context when another write changes it
        final long id = insertLayer(1, 10, "offered", 0);
        em.find(CarAvailability.class, id);
        jdbcTemplate.update("UPDATE car_availability SET day_price = 180, end_date = ? WHERE id = ?", sep(8), id);

        // 2. Act
        final CarAvailability row = dao.reloadCurrentById(carId, id).orElseThrow();

        // 3. Assert
        Assertions.assertEquals(0, new BigDecimal("180").compareTo(row.getDayPriceValue()));
        Assertions.assertEquals(sep(8), row.getEndInclusive());
    }

    @Test
    void testReloadCurrentByIdIsEmptyWhenTheRowIsGone() {
        // 1. Arrange
        final long id = insertLayer(1, 10, "offered", 0);
        em.find(CarAvailability.class, id);
        jdbcTemplate.update("DELETE FROM car_availability WHERE id = ?", id);

        // 2. Act
        final Optional<CarAvailability> row = dao.reloadCurrentById(carId, id);

        // 3. Assert
        Assertions.assertTrue(row.isEmpty());
    }

    @Test
    void testFindOverlappingRangeReadsWhatTheDatabaseHasNow() {
        // 1. Arrange - the row is already in the persistence context when another write changes it
        final long id = insertLayer(1, 20, "offered", 0);
        em.find(CarAvailability.class, id);
        jdbcTemplate.update("UPDATE car_availability SET day_price = 180, end_date = ? WHERE id = ?", sep(10), id);

        // 2. Act
        final List<CarAvailability> rows = dao.findOverlappingRangeByCar(carId, sep(8), sep(15));

        // 3. Assert
        Assertions.assertEquals(1, rows.size());
        Assertions.assertEquals(0, new BigDecimal("180").compareTo(rows.get(0).getDayPriceValue()));
        Assertions.assertEquals(sep(10), rows.get(0).getEndInclusive());
    }

    @Test
    void testFindOverlappingRangeSkipsALoadedRowThatIsGone() {
        // 1. Arrange
        final long gone = insertLayer(1, 20, "offered", 0);
        final long kept = insertLayer(5, 12, "offered", 1);
        em.find(CarAvailability.class, gone);
        jdbcTemplate.update("DELETE FROM car_availability WHERE id = ?", gone);

        // 2. Act
        final List<CarAvailability> rows = dao.findOverlappingRangeByCar(carId, sep(8), sep(15));

        // 3. Assert
        Assertions.assertEquals(List.of(kept), rows.stream().map(CarAvailability::getId).toList());
    }

    @Test
    void testFindOverlappingRangeKeepsAChangeNotYetWritten() {
        // 1. Arrange - this transaction changed the row and has not flushed it
        final long id = insertLayer(1, 20, "offered", 0);
        final CarAvailability row = em.find(CarAvailability.class, id);
        row.change(sep(1), sep(20), new BigDecimal("250.00"), "Av. Santa Fe", null, null,
                row.getCheckInTime(), row.getCheckOutTime(), FIRST);

        // 2. Act
        final List<CarAvailability> rows = dao.findOverlappingRangeByCar(carId, sep(8), sep(15));

        // 3. Assert
        Assertions.assertEquals(0, new BigDecimal("250").compareTo(rows.get(0).getDayPriceValue()));
    }

    @Test
    void testDeleteRemovesOnlyThatRow() {
        // 1. Arrange
        final long id = insertLayer(1, 10, "offered", 0);
        final long other = insertLayer(11, 20, "offered", 1);

        // 2. Act
        dao.delete(id);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(List.of(other),
                jdbcTemplate.queryForList("SELECT id FROM car_availability WHERE car_id = ?", Long.class, carId));
    }

    @ParameterizedTest
    @CsvSource({"5, 1", "6, 1", "7, 0", "11, 0"})
    void testDecidesSomeDayOnOrAfterADate(final int notBeforeDay, final int expectedRows) {
        // 1. Arrange - days 1, 2 and 6 are the ones the first row decides
        final long older = insertLayer(1, 10, "offered", 0);
        insertLayer(3, 5, "withdrawn", 1);
        insertLayer(7, 10, "withdrawn", 2);

        // 2. Act
        final Number rows = (Number) em.createNativeQuery(
                        "SELECT COUNT(*) FROM car_availability ca WHERE ca.id = :id AND "
                                + CarQueries.decidesSomeDay("ca", "today"))
                .setParameter("id", older)
                .setParameter("today", sep(notBeforeDay))
                .getSingleResult();

        // 3. Assert
        Assertions.assertEquals(expectedRows, rows.intValue());
    }
}
