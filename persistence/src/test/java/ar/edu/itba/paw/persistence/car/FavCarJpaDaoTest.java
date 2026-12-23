package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.models.domain.car.FavCarId;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.persistence.car.FavCarDao;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;
import ar.edu.itba.paw.persistence.config.TestClock;

class FavCarJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private FavCarDao dao;

    @Autowired
    private TestClock clock;

    @PersistenceContext
    private EntityManager em;

    private long ownerId;
    private long viewerId;
    private long modelId;

    @BeforeEach
    void seedFixture() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "fav-owner@test.com", "Owner", "Test");
        ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "fav-owner@test.com");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "fav-viewer@test.com", "Viewer", "Test");
        viewerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "fav-viewer@test.com");

        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Toyota", true);
        final Long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Toyota");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Etios", true, "HATCHBACK");
        modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Etios");
    }

    @AfterEach
    void restoreClock() {
        clock.useSystemTime();
    }

    // ----- Fixture helpers (jdbc-only: never call into the DAO under test) -------------------

    private long insertCar(final String plate, final String status) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, model_id, plate, powertrain, transmission, status, created_at, updated_at, minimum_rental_days) "
                + "VALUES (?, ?, ?, 'GASOLINE', 'MANUAL', ?, ?, ?, 1)",
                ownerId, modelId, plate, status, Timestamp.from(now.toInstant()),
                Timestamp.from(now.toInstant()));
        return jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private void insertOfferedPeriod(
            final long carId, final LocalDate start, final LocalDate end, final BigDecimal dayPrice) {
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, day_price, start_point_street, "
                + "check_in_time, check_out_time, kind, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, 'Belgrano', ?, ?, 'offered', ?, ?)",
                carId, start, end, dayPrice, LocalTime.of(10, 0), LocalTime.of(18, 0), createdAt, createdAt);
    }

    private long statementsToLoadFavorites(final int pageSize) {
        final Statistics statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        em.clear();
        statistics.setStatisticsEnabled(true);
        try {
            final long before = statistics.getPrepareStatementCount();
            dao.findFavoriteCarCards(viewerId, Set.of(Car.Status.ACTIVE), 0, pageSize);
            return statistics.getPrepareStatementCount() - before;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private void insertFavorite(final long carId, final long userId, final OffsetDateTime favoritedAt) {
        jdbcTemplate.update(
                "INSERT INTO fav_cars (car_id, user_id, favorited_at) VALUES (?, ?, ?)",
                carId, userId, Timestamp.from(favoritedAt.toInstant()));
    }

    private long countFavoriteRows(final long carId, final long userId) {
        final Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM fav_cars WHERE car_id = ? AND user_id = ?",
                Long.class, carId, userId);
        return count == null ? 0L : count;
    }

    // ----- Tests -----------------------------------------------------------------------------

    @Test
    void testRemoveAllFavoritesOfRemovesOnlyThatUsersMarks() {
        // 1. Arrange — two cars favorited by the viewer, one of them also by another user.
        final long firstCarId = insertCar("FAV201", "active");
        final long secondCarId = insertCar("FAV202", "paused");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "fav-other@test.com", "Other", "Test");
        final long otherId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "fav-other@test.com");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        insertFavorite(firstCarId, viewerId, now);
        insertFavorite(secondCarId, viewerId, now);
        insertFavorite(firstCarId, otherId, now);

        // 2. Act
        dao.removeAllFavoritesOf(viewerId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0L, countFavoriteRows(firstCarId, viewerId));
        Assertions.assertEquals(0L, countFavoriteRows(secondCarId, viewerId));
        Assertions.assertEquals(1L, countFavoriteRows(firstCarId, otherId));
    }

    @Test
    void testAddFavoriteThrowsDataIntegrityViolationWhenThePairWasInsertedConcurrently() {
        // 1. Arrange — another request already inserted this (car, user) pair.
        final long carId = insertCar("FAV090", "active");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act / 3. Assert — the DAO flushes, so the primary-key violation surfaces here.
        Assertions.assertThrows(DataIntegrityViolationException.class,
                () -> dao.addFavorite(carId, viewerId, OffsetDateTime.now()));
    }

    @Test
    void testAddFavoritePersistsRowInFavCarsTable() {
        // 1. Arrange — only seed the car via JdbcTemplate; fav_cars must be empty.
        final long carId = insertCar("FAV001", "active");

        // 2. Act
        dao.addFavorite(carId, viewerId, OffsetDateTime.now());
        em.flush();

        // 3. Assert — read back via JdbcTemplate, not via FavCarDao.
        Assertions.assertEquals(1L, countFavoriteRows(carId, viewerId));
        Assertions.assertEquals(0L, countFavoriteRows(carId, ownerId));
    }

    @Test
    void testIsFavoritedReturnsTrueWhenRowExists() {
        // 1. Arrange — insert the (car, viewer) favorite directly via JdbcTemplate.
        final long carId = insertCar("FAV010", "active");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        final boolean viewerHasIt = dao.isFavorited(carId, viewerId);

        // 3. Assert
        Assertions.assertTrue(viewerHasIt);
    }

    @Test
    void testIsFavoritedReturnsFalseWhenUserHasNotFavoritedCar() {
        // 1. Arrange — the favorite belongs to the viewer, so the (car, owner) pair is absent.
        final long carId = insertCar("FAV011", "active");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        final boolean ownerHasIt = dao.isFavorited(carId, ownerId);

        // 3. Assert
        Assertions.assertFalse(ownerHasIt);
    }

    @Test
    void testRemoveFavoriteDeletesRowFromFavCarsTable() {
        // 1. Arrange — seed both the car and the favorite via JdbcTemplate.
        final long carId = insertCar("FAV002", "active");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        dao.removeFavorite(carId, viewerId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0L, countFavoriteRows(carId, viewerId));
    }

    @Test
    void testRemoveFavoriteKeepsTheMarkOfAnotherUserOnTheSameCar() {
        // 1. Arrange — the viewer has no mark of their own on the car.
        final long carId = insertCar("FAV020", "active");
        insertFavorite(carId, ownerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        dao.removeFavorite(carId, viewerId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(1L, countFavoriteRows(carId, ownerId));
    }

    @Test
    void testFindFavoriteCarCardsReturnsMostRecentFirstAndRespectsStatusFilter() {
        // 1. Arrange — three favorites: one each in ACTIVE, PAUSED and DEACTIVATED. The
        // deactivated one must be filtered out; the remaining two must come back in
        // most-recently-favorited-first order.
        final long activeCarId = insertCar("FAV003", "active");
        final long pausedCarId = insertCar("FAV004", "paused");
        final long deactivatedCarId = insertCar("FAV005", "deactivated");
        final OffsetDateTime base = OffsetDateTime.now(ZoneOffset.UTC).minusHours(3);
        insertFavorite(activeCarId, viewerId, base);
        insertFavorite(pausedCarId, viewerId, base.plusHours(1));
        insertFavorite(deactivatedCarId, viewerId, base.plusHours(2));
        final Set<Car.Status> allowed = Set.of(Car.Status.ACTIVE, Car.Status.PAUSED);

        // 2. Act
        final Page<CarCard> page = dao.findFavoriteCarCards(viewerId, allowed, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of(pausedCarId, activeCarId),
                page.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testFindFavoriteCarCardsBringTheOwnerAndMinimumRentalDays() {
        // 1. Arrange
        final long carId = insertCar("FAV006", "active");
        jdbcTemplate.update("UPDATE cars SET minimum_rental_days = 4 WHERE id = ?", carId);
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        final Page<CarCard> page = dao.findFavoriteCarCards(viewerId, Set.of(Car.Status.ACTIVE), 0, 10);

        // 3. Assert
        final CarCard card = page.getContent().get(0);
        Assertions.assertEquals(Long.valueOf(ownerId), card.getOwnerId());
        Assertions.assertEquals(4, card.getMinimumRentalDays());
        Assertions.assertEquals(Long.valueOf(modelId), card.getModelId());
    }

    @Test
    void testFindFavoriteCarCardsTotalCountIgnoresFavoritesPointingToFilteredStatuses() {
        // 1. Arrange
        final long activeCarId = insertCar("FAVC01", "active");
        final long deactivatedCarId = insertCar("FAVC02", "deactivated");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        insertFavorite(activeCarId, viewerId, now);
        insertFavorite(deactivatedCarId, viewerId, now);

        // 2. Act — DAO owns the total-count side of the 1+1 pagination pattern.
        final long total = dao.findFavoriteCarCards(
                viewerId, Set.of(Car.Status.ACTIVE, Car.Status.PAUSED), 0, 10).getTotalItems();

        // 3. Assert
        Assertions.assertEquals(1L, total);
    }

    @Test
    void testFindFavoriteCarCardsBringsTheFirstPageAndTheWholeTotal() {
        // 1. Arrange — marked in the order A, B, C, so they are listed C, B, A.
        final long carA = insertCar("FAVP01", "active");
        final long carB = insertCar("FAVP02", "active");
        final long carC = insertCar("FAVP03", "active");
        final OffsetDateTime base = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(30);
        insertFavorite(carA, viewerId, base);
        insertFavorite(carB, viewerId, base.plusMinutes(5));
        insertFavorite(carC, viewerId, base.plusMinutes(10));

        // 2. Act
        final Page<CarCard> page = dao.findFavoriteCarCards(viewerId, Set.of(Car.Status.ACTIVE), 0, 2);

        // 3. Assert
        Assertions.assertEquals(List.of(carC, carB),
                page.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
        Assertions.assertEquals(3L, page.getTotalItems());
    }

    @Test
    void testFindFavoriteCarCardsBringsTheSecondPageAndTheWholeTotal() {
        // 1. Arrange — marked in the order A, B, C, so they are listed C, B, A.
        final long carA = insertCar("FAVP01", "active");
        final long carB = insertCar("FAVP02", "active");
        final long carC = insertCar("FAVP03", "active");
        final OffsetDateTime base = OffsetDateTime.now(ZoneOffset.UTC).minusMinutes(30);
        insertFavorite(carA, viewerId, base);
        insertFavorite(carB, viewerId, base.plusMinutes(5));
        insertFavorite(carC, viewerId, base.plusMinutes(10));

        // 2. Act
        final Page<CarCard> page = dao.findFavoriteCarCards(viewerId, Set.of(Car.Status.ACTIVE), 1, 2);

        // 3. Assert
        Assertions.assertEquals(List.of(carA),
                page.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
        Assertions.assertEquals(3L, page.getTotalItems());
    }

    @Test
    void testFindFavoritesReturnsMostRecentFirstAndRespectsStatusFilter() {
        // 1. Arrange
        final long activeCarId = insertCar("FAV101", "active");
        final long pausedCarId = insertCar("FAV102", "paused");
        final long deactivatedCarId = insertCar("FAV103", "deactivated");
        final OffsetDateTime base = OffsetDateTime.now(ZoneOffset.UTC).minusHours(3);
        insertFavorite(activeCarId, viewerId, base);
        insertFavorite(pausedCarId, viewerId, base.plusHours(1));
        insertFavorite(deactivatedCarId, viewerId, base.plusHours(2));

        // 2. Act
        final Page<FavCar> page =
                dao.findFavorites(viewerId, Set.of(Car.Status.ACTIVE, Car.Status.PAUSED), 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of(pausedCarId, activeCarId),
                page.getContent().stream().map(f -> f.getId().getCarId()).collect(Collectors.toList()));
    }

    @Test
    void testFindFavoriteReturnsTheExistingMark() {
        // 1. Arrange
        final long carId = insertCar("FAV104", "active");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        final Optional<FavCar> favorite =
                dao.findFavorite(carId, viewerId, Set.of(Car.Status.ACTIVE, Car.Status.PAUSED));

        // 3. Assert
        Assertions.assertEquals(new FavCarId(carId, viewerId), favorite.orElseThrow().getId());
    }

    @Test
    void testFindFavoriteIsEmptyWhenTheCarIsNotAFavorite() {
        // 1. Arrange
        final long carId = insertCar("FAV105", "active");

        // 2. Act
        final Optional<FavCar> favorite =
                dao.findFavorite(carId, viewerId, Set.of(Car.Status.ACTIVE, Car.Status.PAUSED));

        // 3. Assert
        Assertions.assertTrue(favorite.isEmpty());
    }

    @Test
    void testFindFavoriteReturnsPausedCarWhenAllowed() {
        // 1. Arrange
        final long carId = insertCar("FAV106", "paused");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        final Optional<FavCar> favorite =
                dao.findFavorite(carId, viewerId, Set.of(Car.Status.ACTIVE, Car.Status.PAUSED));

        // 3. Assert
        Assertions.assertTrue(favorite.isPresent());
    }

    @Test
    void testFindFavoriteReturnsEmptyWhenCarStatusIsNotAllowed() {
        // 1. Arrange
        final long carId = insertCar("FAV107", "deactivated");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        final Optional<FavCar> favorite =
                dao.findFavorite(carId, viewerId, Set.of(Car.Status.ACTIVE, Car.Status.PAUSED));

        // 3. Assert
        Assertions.assertTrue(favorite.isEmpty());
    }

    @Test
    void testFindFavoriteReturnsEmptyWhenCarOwnerIsBlocked() {
        // 1. Arrange
        final long carId = insertCar("FAV108", "active");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = 'ADMIN' WHERE id = ?", ownerId);

        // 2. Act
        final Optional<FavCar> favorite =
                dao.findFavorite(carId, viewerId, Set.of(Car.Status.ACTIVE, Car.Status.PAUSED));

        // 3. Assert
        Assertions.assertTrue(favorite.isEmpty());
    }

    @Test
    void testFavoriteCardsReadTodayInTheWallZoneForTheFromPrice() {
        // 1. Arrange — already September in UTC, still August 31 in the wall zone.
        clock.fixAt(Instant.parse("2026-09-01T02:00:00Z"));
        final long carId = insertCar("FAV-WALL", "active");
        insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC));
        insertOfferedPeriod(carId, LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), new BigDecimal("20.00"));

        // 2. Act
        final Page<CarCard> page = dao.findFavoriteCarCards(viewerId, Set.of(Car.Status.ACTIVE), 0, 10);

        // 3. Assert
        Assertions.assertEquals(new BigDecimal("20.00"), page.getContent().get(0).getDayPrice());
    }

    @Test
    void testAFavoritesPageCostsTheSameQueriesWhateverItsSize() {
        // 1. Arrange
        for (int i = 1; i <= 4; i++) {
            final long carId = insertCar("FAV-Q" + i, "active");
            insertFavorite(carId, viewerId, OffsetDateTime.now(ZoneOffset.UTC).minusHours(i));
            insertOfferedPeriod(carId, LocalDate.now(), LocalDate.now().plusDays(10), new BigDecimal("50.00"));
        }
        final long forOneCar = statementsToLoadFavorites(1);

        // 2. Act
        final long forFourCars = statementsToLoadFavorites(4);

        // 3. Assert
        Assertions.assertEquals(forOneCar, forFourCars);
    }
}
