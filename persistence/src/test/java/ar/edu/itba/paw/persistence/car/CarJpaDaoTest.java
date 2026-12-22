package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.persistence.car.CarDao;
import ar.edu.itba.paw.persistence.config.TestClock;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

/** Phase 1 coverage: Car JPA mapping for the new status / description / timestamps / rating columns. */
class CarJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private CarDao dao;

    @Autowired
    private CarSearchDao searchDao;

    @Autowired
    private TestClock clock;

    @PersistenceContext
    private EntityManager em;

    private long ownerId;

    @BeforeEach
    void fixToday() {
        clock.fixAt(Instant.parse("2026-06-01T15:00:00Z"));
    }

    @AfterEach
    void restoreClock() {
        clock.useSystemTime();
    }

    @BeforeEach
    void seedOwner() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "car-owner@test.com", "Owner", "Test");
        ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "car-owner@test.com");
    }

    @Test
    void testCreateCarPersistsStatusActiveAndTimestamps() {
        // 1. Arrange — seed a brand and model so createCar has a valid carModelId
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Toyota", true);
        final Long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Toyota");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Yaris", true, "HATCHBACK");
        final Long carModelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Yaris");

        // 2. Act
        final Car created = dao.createCar(
                ownerId, "AAA111", carModelId,
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        em.flush();

        // 3. Assert — verify state with JdbcTemplate, not by re-reading via the DAO.
        final String status = jdbcTemplate.queryForObject(
                "SELECT status FROM cars WHERE id = ?", String.class, created.getId());
        final OffsetDateTime createdAt = jdbcTemplate.queryForObject(
                "SELECT created_at FROM cars WHERE id = ?", OffsetDateTime.class, created.getId());
        final OffsetDateTime updatedAt = jdbcTemplate.queryForObject(
                "SELECT updated_at FROM cars WHERE id = ?", OffsetDateTime.class, created.getId());
        Assertions.assertEquals("active", status);
        Assertions.assertNotNull(createdAt);
        Assertions.assertNotNull(updatedAt);
    }

    @Test
    void testEntityReadsStatusEnumFromLowercaseStringInDb() {
        // 1. Arrange — insert a car directly with a non-default status via JdbcTemplate (no DAO call).
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, "
                        + "status, description, created_at, updated_at, rating_avg) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                ownerId, "BBB222",
                "AUTOMATIC", "GASOLINE",
                "admin_paused", "Some description", now, now, new BigDecimal("4.50"));
        final long carId = jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, "BBB222");

        // 2. Act
        final Optional<Car> found = dao.getCarById(carId);

        // 3. Assert
        Assertions.assertTrue(found.isPresent());
        final Car car = found.get();
        Assertions.assertEquals(Car.Status.ADMIN_PAUSED, car.getStatus());
        Assertions.assertEquals(Optional.of("Some description"), car.getDescription());
        Assertions.assertEquals(0, new BigDecimal("4.50").compareTo(car.getRatingAvg().orElseThrow()));
    }

    @Test
    void testEntityMutationFlushesStatusToLowercaseInDb() {
        // 1. Arrange — seed via JdbcTemplate, then load through the EntityManager (not the DAO under test).
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                ownerId, "CCC333", "MANUAL", "GASOLINE",
                "active", now, now);
        final long carId = jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, "CCC333");
        final Car managed = em.find(Car.class, carId);

        // 2. Act
        managed.setStatus(Car.Status.LACK_DOC);
        em.flush();

        // 3. Assert
        final String status = jdbcTemplate.queryForObject(
                "SELECT status FROM cars WHERE id = ?", String.class, carId);
        Assertions.assertEquals("lack_doc", status);
    }

    /**
     * Seeds the market-insight fixture: catalog + three active cars (two Corolla peers, one
     * Ford Ka outlier). Corolla A has segment prices 80/50 (per-car MIN = 50), Corolla B has
     * 120, and the Ka has 200 (must never leak into Corolla stats). Returns Corolla A's id so
     * the exclusion variant can leave it out.
     */
    private long seedCorollaMarketInsightFixture() {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Toyota", true);
        final long toyotaBrandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Toyota");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                toyotaBrandId, "Corolla", true, "SEDAN");
        final long corollaModelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Corolla");

        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Ford", true);
        final long fordBrandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Ford");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                fordBrandId, "Ka", true, "HATCHBACK");
        final long kaModelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Ka");

        final long corollaAId = insertCar(
                ownerId, "COR001", corollaModelId,
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long corollaBId = insertCar(
                ownerId, "COR002", corollaModelId,
                2020, Car.Powertrain.GASOLINE, Car.Transmission.AUTOMATIC);
        final long kaId = insertCar(
                ownerId, "KA0001", kaModelId,
                2018, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertOfferedAvailability(corollaAId, new BigDecimal("80.00"), t);
        insertOfferedAvailability(corollaAId, new BigDecimal("50.00"), t.plusDays(1));
        insertOfferedAvailability(corollaBId, new BigDecimal("120.00"), t);
        insertOfferedAvailability(kaId, new BigDecimal("200.00"), t);
        return corollaAId;
    }

    @Test
    void testFindActiveDayPriceMarketInsightByBrandAndModelAggregatesPerCarMinPrice() {
        // 1. Arrange
        seedCorollaMarketInsightFixture();

        // 2. Act — market stats for Toyota Corolla (two cars, per-car min prices 50 and 120).
        final Optional<CarPriceMarketInsight> market = searchDao.findActiveDayPriceMarketInsightByBrandAndModel(
                "Toyota", "Corolla", null);

        // 3. Assert — per-car MIN aggregation (not raw segment count), Ka excluded by model.
        Assertions.assertTrue(market.isPresent());
        final CarPriceMarketInsight insight = market.get();
        Assertions.assertEquals(0, new BigDecimal("50.00").compareTo(insight.getMinPrice()));
        Assertions.assertEquals(0, new BigDecimal("120.00").compareTo(insight.getMaxPrice()));
        Assertions.assertEquals(0, new BigDecimal("85.00").compareTo(insight.getAveragePrice()));
        Assertions.assertEquals(2L, insight.getSampleCount());
    }

    @Test
    void testFindActiveDayPriceMarketInsightByBrandAndModelExcludesGivenCar() {
        // 1. Arrange
        final long corollaAId = seedCorollaMarketInsightFixture();

        // 2. Act — same pair but excluding Corolla A: only Corolla B (min price 120) remains.
        final Optional<CarPriceMarketInsight> excludingCorollaA = searchDao.findActiveDayPriceMarketInsightByBrandAndModel(
                "Toyota", "Corolla", corollaAId);

        // 3. Assert
        Assertions.assertTrue(excludingCorollaA.isPresent());
        final CarPriceMarketInsight excluded = excludingCorollaA.get();
        Assertions.assertEquals(0, new BigDecimal("120.00").compareTo(excluded.getMinPrice()));
        Assertions.assertEquals(0, new BigDecimal("120.00").compareTo(excluded.getMaxPrice()));
        Assertions.assertEquals(0, new BigDecimal("120.00").compareTo(excluded.getAveragePrice()));
        Assertions.assertEquals(1L, excluded.getSampleCount());
    }

    @Test
    void testFindActiveDayPriceMarketInsightByBrandAndModelIgnoresExpiredAndCoveredPrices() {
        // 1. Arrange — both cars have a cheaper row that decides no day from today on.
        final long modelId = insertModel("Toyota", "Corolla");
        final long expiredId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long coveredId = insertCar(
                ownerId, "COR002", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(expiredId, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), "10.00", "offered", t);
        insertAvailability(expiredId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        insertAvailability(coveredId, LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20), "10.00", "offered", t);
        insertAvailability(coveredId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "200.00", "offered",
                t.plusDays(1));

        // 2. Act
        final Optional<CarPriceMarketInsight> market =
                searchDao.findActiveDayPriceMarketInsightByBrandAndModel("Toyota", "Corolla", null);

        // 3. Assert
        final CarPriceMarketInsight insight = market.orElseThrow();
        Assertions.assertEquals(0, new BigDecimal("150.00").compareTo(insight.getAveragePrice()));
        Assertions.assertEquals(0, new BigDecimal("100.00").compareTo(insight.getMinPrice()));
        Assertions.assertEquals(2L, insight.getSampleCount());
    }

    @Test
    void testFindActiveDayPricesForBrandModelPairsLeavesOutACarWithEveryDayWithdrawn() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long offeredId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long withdrawnId = insertCar(
                ownerId, "COR002", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(offeredId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        insertAvailability(withdrawnId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "10.00", "offered", t);
        insertAvailability(withdrawnId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "10.00", "withdrawn",
                t.plusDays(1));

        // 2. Act
        final List<CarModelPriceSample> samples =
                searchDao.findActiveDayPricesForBrandModelPairs(List.of("Toyota"), List.of("Corolla"));

        // 3. Assert
        Assertions.assertEquals(List.of(offeredId),
                samples.stream().map(CarModelPriceSample::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsComparesMarketBandsWithoutExpiredPrices() {
        // 1. Arrange — with its expired price the 100.00 car would look below the average of its two peers.
        final long modelId = insertModel("Toyota", "Corolla");
        final long comparedId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long firstPeerId = insertCar(
                ownerId, "COR002", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long secondPeerId = insertCar(
                ownerId, "COR003", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(comparedId, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), "10.00", "offered", t);
        insertAvailability(comparedId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        insertAvailability(firstPeerId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        insertAvailability(secondPeerId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        final CarSearchCriteria criteria = CarSearchCriteria.builder()
                .browseWallDate(LocalDate.of(2026, 6, 2))
                .priceMarketPositions(List.of(PriceMarketPosition.BELOW_MARKET))
                .page(0)
                .uiPageSize(10)
                .build();

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(criteria);

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
    }

    @Test
    void testSearchCarCardsHidesACarWithEveryUpcomingDayWithdrawn() {
        // 1. Arrange — the withdrawal leaves only May to the offered row, before today.
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(browseCriteria().build());

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
        Assertions.assertEquals(0L, result.getTotalItems());
    }

    @Test
    void testGetMostRecentCarCardsHidesACarWithEveryUpcomingDayWithdrawn() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Page<CarCard> result = searchDao.getMostRecentCarCards(0, 10, LocalDate.of(2026, 6, 2), null);

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
        Assertions.assertEquals(0L, result.getTotalItems());
    }

    @Test
    void testFindSimilarCarCardsHidesACarWithEveryUpcomingDayWithdrawn() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long referenceId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long offeredId = insertCar(
                ownerId, "COR002", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long withdrawnId = insertCar(
                ownerId, "COR003", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(offeredId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        insertAvailability(withdrawnId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
        insertAvailability(withdrawnId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Page<CarCard> similar =
                searchDao.findSimilarCarCards(referenceId, 0, 10, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(List.of(offeredId),
                similar.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
        Assertions.assertEquals(1L, similar.getTotalItems());
    }

    @Test
    void testFindSimilarCarCardsBringsOnePageAndTheTotalOfTheType() {
        // 1. Arrange — three similar cars, rated from the last to the first, and one of another type.
        final long modelId = insertModel("Toyota", "Corolla");
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        final long referenceId = insertCar(
                ownerId, "COR000", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final List<Long> similarIds = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            final long id = insertCar(
                    ownerId, "COR00" + i, modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
            jdbcTemplate.update("UPDATE cars SET rating_avg = ? WHERE id = ?", i, id);
            insertAvailability(id, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);
            similarIds.add(id);
        }
        final long otherModelId = insertModel("Ford", "Ranger");
        jdbcTemplate.update("UPDATE car_models SET type = 'PICKUP' WHERE id = ?", otherModelId);
        final long otherTypeId = insertCar(
                ownerId, "RAN001", otherModelId, 2020, Car.Powertrain.DIESEL, Car.Transmission.MANUAL);
        insertAvailability(otherTypeId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered", t);

        // 2. Act
        final Page<CarCard> secondPage =
                searchDao.findSimilarCarCards(referenceId, 1, 2, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(List.of(similarIds.get(0)),
                secondPage.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
        Assertions.assertEquals(3L, secondPage.getTotalItems());
    }

    @Test
    void testFindSimilarCarCardsBringTheOwnerAndMinimumRentalDays() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long referenceId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long similarId = insertCar(
                ownerId, "COR002", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update("UPDATE cars SET minimum_rental_days = 4 WHERE id = ?", similarId);
        insertAvailability(similarId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "100.00", "offered",
                OffsetDateTime.parse("2026-04-01T10:00:00Z"));

        // 2. Act
        final Page<CarCard> similar =
                searchDao.findSimilarCarCards(referenceId, 0, 10, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(1, similar.getContent().size());
        Assertions.assertEquals(Long.valueOf(ownerId), similar.getContent().get(0).getOwnerId());
        Assertions.assertEquals(4, similar.getContent().get(0).getMinimumRentalDays());
        Assertions.assertFalse(similar.getContent().get(0).isModelPendingValidation());
        Assertions.assertEquals(Long.valueOf(modelId), similar.getContent().get(0).getModelId());
        Assertions.assertEquals(new BigDecimal("100.00"), similar.getContent().get(0).getDayPrice());
    }

    @Test
    void testGetCheapestCarCardsOrdersAndPricesWithoutExpiredPeriods() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long cheapestId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long expiredCheapId = insertCar(
                ownerId, "COR002", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(cheapestId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered", t);
        insertAvailability(expiredCheapId, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), "10.00", "offered", t);
        insertAvailability(expiredCheapId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "80.00", "offered", t);

        // 2. Act
        final Page<CarCard> result = searchDao.getCheapestCarCards(0, 10, LocalDate.of(2026, 6, 2), null);

        // 3. Assert
        Assertions.assertEquals(List.of(cheapestId, expiredCheapId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
        Assertions.assertEquals(List.of(new BigDecimal("50.00"), new BigDecimal("80.00")),
                result.getContent().stream().map(CarCard::getDayPrice).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsFiltersByThePriceShownOnTheCard() {
        // 1. Arrange — the card says 50.00, whatever the dearer period costs.
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered", t);
        insertAvailability(carId, LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), "100.00", "offered", t);

        // 2. Act
        final Page<CarCard> result =
                searchDao.searchCarCards(browseCriteria().minPrice(new BigDecimal("80.00")).build());

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
    }

    @Test
    void testSearchCarCardsDoesNotFindACarByTheNeighborhoodOfACoveredPeriod() {
        // 1. Arrange — the newer row moves the meeting point from neighborhood 5 to 22.
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered", t);
        jdbcTemplate.update("UPDATE car_availability SET neighborhood_id = 5 WHERE car_id = ?", carId);
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "60.00", "offered",
                t.plusDays(1));
        jdbcTemplate.update(
                "UPDATE car_availability SET neighborhood_id = 22 WHERE car_id = ? AND day_price = 60", carId);

        // 2. Act
        final Page<CarCard> result =
                searchDao.searchCarCards(browseCriteria().neighborhoodIds(List.of(5L)).build());

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
    }

    @Test
    void testSearchCarCardsKeepsTheCarPriceWhenFilteringByNeighborhood() {
        // 1. Arrange — the car meets in neighborhood 5 at 50.00 in June and in 22 at 100.00 in July.
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered", t);
        insertAvailability(carId, LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), "100.00", "offered", t);
        jdbcTemplate.update(
                "UPDATE car_availability SET neighborhood_id = 22 WHERE car_id = ? AND day_price = 100", carId);

        // 2. Act
        final Page<CarCard> result =
                searchDao.searchCarCards(browseCriteria().neighborhoodIds(List.of(22L)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(new BigDecimal("50.00")),
                result.getContent().stream().map(CarCard::getDayPrice).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByDatesHidesACarWithADayOfTheRangeWithdrawn() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered",
                t);
        insertAvailability(carId, LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15), "50.00", "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)));

        // 3. Assert
        Assertions.assertEquals(List.of(),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByDatesFindsACarOfferedAgainOverAWithdrawal() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered",
                t);
        insertAvailability(carId, LocalDate.of(2026, 6, 12), LocalDate.of(2026, 6, 16), "50.00", "withdrawn",
                t.plusDays(1));
        insertAvailability(carId, LocalDate.of(2026, 6, 12), LocalDate.of(2026, 6, 16), "50.00", "offered",
                t.plusDays(2));

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)));

        // 3. Assert
        Assertions.assertEquals(List.of(carId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByDatesFindsACarWithAWithdrawalRightOutsideTheRange() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered",
                t);
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 9), "50.00", "withdrawn",
                t.plusDays(1));
        insertAvailability(carId, LocalDate.of(2026, 6, 21), LocalDate.of(2026, 6, 30), "50.00", "withdrawn",
                t.plusDays(2));

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)));

        // 3. Assert
        Assertions.assertEquals(List.of(carId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByDatesHidesACarWhoseRangeCrossesTwoPeriods() {
        // 1. Arrange — a booking names one availability, so it cannot span both.
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15), "50.00", "offered",
                t);
        insertAvailability(carId, LocalDate.of(2026, 6, 16), LocalDate.of(2026, 6, 30), "50.00", "offered",
                t.plusDays(1));

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)));

        // 3. Assert
        Assertions.assertEquals(List.of(),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByDatesHidesARangeThatStartsBeforeTheFirstBookableDay() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered",
                t);

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 5)));

        // 3. Assert
        Assertions.assertEquals(List.of(),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @ParameterizedTest
    @CsvSource({
            "2026-06-20, , true",
            "2026-06-21, , false",
            "2020-01-01, , true",
            ", 2026-06-10, true",
            ", 2026-06-09, false",
            ", 2026-06-01, false"
    })
    void testSearchCarCardsByOneDateFindsACarThatOffersSomeDayOnItsSide(
            final LocalDate from, final LocalDate until, final boolean found) {
        // 1. Arrange — of June, only the days from the 10th to the 20th stay offered.
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered", t);
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 9), "50.00", "withdrawn",
                t.plusDays(1));
        insertAvailability(carId, LocalDate.of(2026, 6, 21), LocalDate.of(2026, 6, 30), "50.00", "withdrawn",
                t.plusDays(2));
        final CarSearchCriteria criteria = browseCriteria()
                .availabilityRange(
                        from == null ? null : from.atStartOfDay(AppTimezone.WALL_ZONE).toInstant(),
                        until == null ? null : until.plusDays(1).atStartOfDay(AppTimezone.WALL_ZONE).toInstant())
                .build();

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(found ? List.of(carId) : List.of(),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByMonthHidesACarWithTheMonthWithdrawn() {
        // 1. Arrange — July keeps the car in the catalog.
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 7, 31), "50.00", "offered",
                t);
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "withdrawn",
                t.plusDays(1));

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(browseCriteria().flexibleMonth(YearMonth.of(2026, 6)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByMonthFindsACarWithOneDayOfTheMonthLeft() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 7, 31), "50.00", "offered",
                t);
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 14), "50.00", "withdrawn",
                t.plusDays(1));
        insertAvailability(carId, LocalDate.of(2026, 6, 16), LocalDate.of(2026, 6, 30), "50.00", "withdrawn",
                t.plusDays(2));

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(browseCriteria().flexibleMonth(YearMonth.of(2026, 6)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(carId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByMonthIgnoresTheDaysOfTheMonthAlreadyPast() {
        // 1. Arrange — June 1 is before the first bookable day.
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 1), "50.00", "offered",
                t);
        insertAvailability(carId, LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), "50.00", "offered",
                t.plusDays(1));

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(browseCriteria().flexibleMonth(YearMonth.of(2026, 6)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testFindActiveDayPricesForBrandModelPairsReturnsOneRowPerEligibleCarAcrossPairs() {
        // 1. Arrange — same fixture shape as the single-pair insight test, but requesting both
        // brand/model pairs in one batched call.
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Toyota", true);
        final long toyotaBrandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Toyota");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                toyotaBrandId, "Corolla", true, "SEDAN");
        final long corollaModelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Corolla");

        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Ford", true);
        final long fordBrandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Ford");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                fordBrandId, "Ka", true, "HATCHBACK");
        final long kaModelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Ka");

        final long corollaAId = insertCar(
                ownerId, "COR001", corollaModelId,
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long corollaBId = insertCar(
                ownerId, "COR002", corollaModelId,
                2020, Car.Powertrain.GASOLINE, Car.Transmission.AUTOMATIC);
        final long kaId = insertCar(
                ownerId, "KA0001", kaModelId,
                2018, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertOfferedAvailability(corollaAId, new BigDecimal("80.00"), t);
        insertOfferedAvailability(corollaAId, new BigDecimal("50.00"), t.plusDays(1));
        insertOfferedAvailability(corollaBId, new BigDecimal("120.00"), t);
        insertOfferedAvailability(kaId, new BigDecimal("200.00"), t);

        // 2. Act — one call for both pairs at once (this is what replaced the former per-card N+1 loop).
        final List<CarModelPriceSample> samples =
                searchDao.findActiveDayPricesForBrandModelPairs(List.of("Toyota", "Ford"), List.of("Corolla", "Ka"));

        // 3. Assert — one row per eligible car (its per-car MIN(day_price)), across both pairs.
        Assertions.assertEquals(3, samples.size());
        final var byCarId = samples.stream()
                .collect(Collectors.toMap(CarModelPriceSample::getCarId, s -> s));
        Assertions.assertEquals(0, new BigDecimal("50.00").compareTo(byCarId.get(corollaAId).getMinPrice()));
        Assertions.assertEquals(0, new BigDecimal("120.00").compareTo(byCarId.get(corollaBId).getMinPrice()));
        Assertions.assertEquals(0, new BigDecimal("200.00").compareTo(byCarId.get(kaId).getMinPrice()));
        Assertions.assertEquals("Ka", byCarId.get(kaId).getModel());
    }

    @Test
    void testFindActiveDayPricesForBrandModelPairsReturnsEmptyForEmptyInput() {
        // 1. Arrange — no fixtures needed.

        // 2. Act
        final List<CarModelPriceSample> samples =
                searchDao.findActiveDayPricesForBrandModelPairs(List.of(), List.of());

        // 3. Assert
        Assertions.assertTrue(samples.isEmpty());
    }

    @Test
    void testUpdateMinimumRentalDaysPersistsValueViaJdbcTemplate() {
        // 1. Arrange — seed catalog + a car directly via JdbcTemplate (no DAO call).
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Honda", true);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Honda");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Civic", true, "SEDAN");
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Civic");

        final long carId = insertCar(
                ownerId, "HON001", modelId,
                2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        dao.updateMinimumRentalDays(carId, 3);
        em.flush();

        // 3. Assert
        final int persisted = jdbcTemplate.queryForObject(
                "SELECT minimum_rental_days FROM cars WHERE id = ?", Integer.class, carId);
        Assertions.assertEquals(3, persisted);
    }

    @Test
    void testSearchCarCardsExcludesCarsWhoseMinimumRentalDaysExceedsRangeLength() {
        // 1. Arrange — seed catalog + two cars directly via JdbcTemplate (no DAO call).
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Hyundai", true);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Hyundai");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Elantra", true, "SEDAN");
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Elantra");

        final long fitsMinId = insertCar(
                ownerId, "HYU001", modelId,
                2022, Car.Powertrain.GASOLINE, Car.Transmission.AUTOMATIC);
        final long exceedsMinId = insertCar(
                ownerId, "HYU002", modelId,
                2022, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        final OffsetDateTime createdAt = OffsetDateTime.parse("2030-01-01T00:00:00Z");
        insertOfferedAvailability(fitsMinId, LocalDate.of(2030, 6, 1), LocalDate.of(2030, 6, 30),
                new BigDecimal("50.00"), createdAt);
        insertOfferedAvailability(exceedsMinId, LocalDate.of(2030, 6, 1), LocalDate.of(2030, 6, 30),
                new BigDecimal("50.00"), createdAt);

        jdbcTemplate.update("UPDATE cars SET minimum_rental_days = ? WHERE id = ?", 1, fitsMinId);
        jdbcTemplate.update("UPDATE cars SET minimum_rental_days = ? WHERE id = ?", 5, exceedsMinId);

        // Search range of 1 day: only fitsMin (minDays=1) should appear; exceedsMin (minDays=5) excluded.
        final Instant rangeStart = LocalDate.of(2030, 6, 10)
                .atStartOfDay(AppTimezone.WALL_ZONE).toInstant();
        final Instant rangeEndExclusive = LocalDate.of(2030, 6, 11)
                .atStartOfDay(AppTimezone.WALL_ZONE).toInstant();
        final CarSearchCriteria criteria = CarSearchCriteria.builder()
                .availabilityRange(rangeStart, rangeEndExclusive)
                .browseWallDate(LocalDate.of(2030, 6, 1))
                .page(0)
                .uiPageSize(10)
                .sortBy("date")
                .sortDirection("desc")
                .build();

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(criteria);

        // 3. Assert
        final List<Long> ids = result.getContent().stream()
                .map(CarCard::getCarId)
                .collect(Collectors.toList());
        Assertions.assertTrue(ids.contains(fitsMinId), "Car with minDays=1 should be included");
        Assertions.assertFalse(ids.contains(exceedsMinId), "Car with minDays=5 should be excluded for 1-day range");
    }

    @Test
    void testSearchCarCardsWithAvailabilityRangeReturnsOnlyCarsCoveringWholeWallRange() {
        // 1. Arrange — seed catalog + two cars directly via JdbcTemplate (no DAO call).
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Toyota", true);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Toyota");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Corolla", true, "SEDAN");
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Corolla");

        final long outsideRangeId = insertCar(
                ownerId, "OUT111", modelId,
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long coversRangeId = insertCar(
                ownerId, "IN1111", modelId,
                2020, Car.Powertrain.GASOLINE, Car.Transmission.AUTOMATIC);

        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-06-01T10:00:00Z");
        insertOfferedAvailability(
                outsideRangeId,
                LocalDate.of(2026, 6, 1),
                LocalDate.of(2026, 6, 10),
                new BigDecimal("20.00"),
                createdAt);
        insertOfferedAvailability(
                coversRangeId,
                LocalDate.of(2026, 6, 15),
                LocalDate.of(2026, 6, 30),
                new BigDecimal("25.00"),
                createdAt.plusMinutes(1));

        final Instant rangeStart = LocalDate.of(2026, 6, 15)
                .atStartOfDay(AppTimezone.WALL_ZONE)
                .toInstant();
        final Instant rangeEndExclusive = LocalDate.of(2026, 6, 19)
                .atStartOfDay(AppTimezone.WALL_ZONE)
                .toInstant();
        final CarSearchCriteria criteria = CarSearchCriteria.builder()
                .availabilityRange(rangeStart, rangeEndExclusive)
                .browseWallDate(LocalDate.of(2026, 6, 1))
                .page(0)
                .uiPageSize(10)
                .sortBy("date")
                .sortDirection("desc")
                .build();

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(1, result.getContent().size());
        Assertions.assertEquals(coversRangeId, result.getContent().get(0).getCarId());
        Assertions.assertEquals(1L, result.getTotalItems());
    }

    @Test
    void testGetOwnerCarCardsUsesFirstImageSkippingLeadingVideo() {
        // 1. Arrange
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Toyota", true);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Toyota");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Yaris", true, "HATCHBACK");
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Yaris");

        final long carId = insertCar(
                ownerId, "VID111", modelId,
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES (?, ?, ?)",
                "cover.jpg",
                "image/jpeg",
                new byte[] {1, 2, 3});
        final long imageId = jdbcTemplate.queryForObject(
                "SELECT id FROM images WHERE image_name = ?", Long.class, "cover.jpg");

        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                ownerId,
                "intro.mp4",
                "video/mp4",
                new byte[] {4, 5, 6},
                3L,
                now);
        final long storedFileId = jdbcTemplate.queryForObject(
                "SELECT id FROM stored_files WHERE file_name = ?", Long.class, "intro.mp4");

        jdbcTemplate.update(
                "INSERT INTO car_pictures (car_id, image_id, stored_file_id, display_order, created_at, updated_at) "
                        + "VALUES (?, NULL, ?, 1, ?, ?)",
                carId,
                storedFileId,
                now,
                now);
        jdbcTemplate.update(
                "INSERT INTO car_pictures (car_id, image_id, stored_file_id, display_order, created_at, updated_at) "
                        + "VALUES (?, ?, NULL, 2, ?, ?)",
                carId,
                imageId,
                now,
                now);

        insertOfferedAvailability(carId, new BigDecimal("30.00"), now);

        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(ownerId)
                .page(0)
                .pageSize(10)
                .carStatusFilters(List.of("active"))
                .sortBy("date")
                .sortDirection("desc")
                .build();

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(criteria);

        // 3. Assert
        final Optional<CarCard> card = result.getContent().stream()
                .filter(c -> c.getCarId() == carId)
                .findFirst();
        final long coverPictureId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_pictures WHERE car_id = ? AND image_id = ?", Long.class, carId, imageId);
        Assertions.assertTrue(card.isPresent());
        Assertions.assertEquals(coverPictureId, card.get().getCoverPictureId());
    }

    @Test
    void testGetOwnerCarCardsPricesCarsWithoutExpiredPeriods() {
        // 1. Arrange — the second car has nothing left to offer, so it stays in the list without a price.
        final long modelId = insertModel("Toyota", "Corolla");
        final long offeredId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long expiredId = insertCar(
                ownerId, "COR002", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(offeredId, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), "10.00", "offered", t);
        insertAvailability(offeredId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "80.00", "offered", t);
        insertAvailability(expiredId, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), "10.00", "offered", t);
        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(ownerId)
                .page(0).pageSize(10).sortBy("price").sortDirection("asc").prioritizeRefundPending(true).build();

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(offeredId, expiredId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
        Assertions.assertEquals(new BigDecimal("80.00"), result.getContent().get(0).getDayPrice());
        Assertions.assertNull(result.getContent().get(1).getDayPrice());
        Assertions.assertEquals(2L, result.getTotalItems());
    }

    @Test
    void testGetOwnerCarCardsBringTheIdsOfAPendingModelAndItsBrand() {
        // 1. Arrange
        final long modelId = insertModel("Fiat", "Cronos");
        jdbcTemplate.update("UPDATE car_models SET validated = FALSE WHERE id = ?", modelId);
        insertCar(ownerId, "PEN001", modelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(
                OwnerCarSearchCriteria.builderFor(ownerId).page(0).pageSize(10).build());

        // 3. Assert
        final CarCard card = result.getContent().get(0);
        Assertions.assertEquals(Long.valueOf(modelId), card.getModelId());
        Assertions.assertEquals(Long.valueOf(brandIdOf(modelId)), card.getBrandId());
    }

    @Test
    void testGetOwnerCarCardsBringACarWithoutAModel() {
        // 1. Arrange — an admin rejected its model
        final long modelId = insertModel("Fiat", "Cronos");
        final long carId = insertCar(
                ownerId, "NOM001", modelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update("UPDATE cars SET model_id = NULL WHERE id = ?", carId);

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(
                OwnerCarSearchCriteria.builderFor(ownerId).page(0).pageSize(10).build());

        // 3. Assert
        final CarCard card = result.getContent().get(0);
        Assertions.assertEquals(carId, card.getCarId());
        Assertions.assertNull(card.getModelId());
        Assertions.assertNull(card.getBrandId());
    }

    @Test
    void testGetOwnerCarCardsFiltersByThePriceShownOnTheCard() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"),
                2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(carId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "50.00", "offered", t);
        insertAvailability(carId, LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), "100.00", "offered", t);
        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(ownerId)
                .page(0).pageSize(10).minPrice(new BigDecimal("80.00")).build();

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(criteria);

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
        Assertions.assertEquals(0L, result.getTotalItems());
    }

    @Test
    void testGetOwnerCarCardsCountsOnlyTheCarsThatMatchEveryFilter() {
        // 1. Arrange
        final long corollaId = insertModel("Toyota", "Corolla");
        final long kaId = insertModel("Ford", "Ka");
        final long matchId = insertCar(
                ownerId, "COR001", corollaId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertCar(ownerId, "COR002", corollaId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.AUTOMATIC);
        insertCar(ownerId, "KA0001", kaId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(ownerId)
                .page(0).pageSize(10)
                .carStatusFilters(List.of("active"))
                .textQuery("corolla")
                .carTypes(List.of(Car.Type.SEDAN))
                .transmissions(List.of(Car.Transmission.MANUAL))
                .powertrains(List.of(Car.Powertrain.GASOLINE))
                .sortBy("name").sortDirection("asc")
                .build();

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(matchId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
        Assertions.assertEquals(1L, result.getTotalItems());
    }

    @Test
    void testGetOwnerCarCardsKeepsTheCarsThatReachTheMinimumRating() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        insertRatedCar("COR001", modelId, "3.90");
        final long ratedFourId = insertRatedCar("COR002", modelId, "4.00");
        insertRatedCar("COR003", modelId, null);
        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(ownerId)
                .page(0).pageSize(10)
                .minimumRatings(List.of(MinimumRating.FIVE, MinimumRating.FOUR))
                .build();

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(ratedFourId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsKeepsTheCarsThatReachTheMinimumRating() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        final long belowId = insertRatedCar("COR001", modelId, "3.90");
        final long ratedFourId = insertRatedCar("COR002", modelId, "4.00");
        insertOfferedAvailability(belowId, new BigDecimal("100.00"), createdAt);
        insertOfferedAvailability(ratedFourId, new BigDecimal("100.00"), createdAt);

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(
                browseCriteria().minimumRatings(List.of(MinimumRating.FIVE, MinimumRating.FOUR)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(ratedFourId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsKeepsTheCarsWithTheAskedTypeTransmissionAndPowertrain() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        final long matchId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.HYBRID, Car.Transmission.AUTOMATIC);
        final long manualId = insertCar(
                ownerId, "COR002", modelId, 2020, Car.Powertrain.HYBRID, Car.Transmission.MANUAL);
        final long gasolineId = insertCar(
                ownerId, "COR003", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.AUTOMATIC);
        for (final long carId : new long[] {matchId, manualId, gasolineId}) {
            insertOfferedAvailability(carId, new BigDecimal("100.00"), createdAt);
        }

        // 2. Act
        final Page<CarCard> result = searchDao.searchCarCards(browseCriteria()
                .carTypes(List.of(Car.Type.SEDAN, Car.Type.SUV))
                .transmissions(List.of(Car.Transmission.AUTOMATIC))
                .powertrains(List.of(Car.Powertrain.HYBRID, Car.Powertrain.ELECTRIC))
                .build());

        // 3. Assert
        Assertions.assertEquals(List.of(matchId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    /**
     * Seeds two cars (one of a regular owner, one of a blocked owner) sharing brand/model and
     * availability period so the catalog visibility contract can be exercised in isolation by
     * each consumer of the blocked-owner filter.
     */
    private long[] seedBlockedOwnerCatalogFixture() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since, blocked, block_reason)"
                        + " VALUES (?, ?, ?, CURRENT_DATE, ?, ?)",
                "blocked-owner@test.com", "Bad", "Owner", true, "ADMIN");
        final long blockedOwnerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "blocked-owner@test.com");

        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Volkswagen", true);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Volkswagen");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Gol", true, "HATCHBACK");
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Gol");

        final long visibleCarId = insertCar(
                ownerId, "VIS001", modelId,
                2022, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long hiddenCarId = insertCar(
                blockedOwnerId, "HID001", modelId,
                2022, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        final OffsetDateTime createdAt = OffsetDateTime.parse("2030-01-01T00:00:00Z");
        insertOfferedAvailability(visibleCarId, LocalDate.of(2030, 6, 1), LocalDate.of(2030, 6, 30),
                new BigDecimal("40.00"), createdAt);
        insertOfferedAvailability(hiddenCarId, LocalDate.of(2030, 6, 1), LocalDate.of(2030, 6, 30),
                new BigDecimal("40.00"), createdAt);

        return new long[] {visibleCarId, hiddenCarId};
    }

    @Test
    void testSearchCarCardsExcludesCarsOfBlockedOwners() {
        // 1. Arrange
        final long[] ids = seedBlockedOwnerCatalogFixture();
        final long visibleCarId = ids[0];
        final long hiddenCarId = ids[1];
        final CarSearchCriteria criteria = CarSearchCriteria.builder()
                .browseWallDate(LocalDate.of(2030, 6, 1))
                .sortBy("date").sortDirection("desc")
                .build();

        // 2. Act — Act the public browse pagination API.
        final Page<CarCard> page = searchDao.searchCarCards(criteria);

        // 3. Assert — only the car owned by the non-blocked owner is visible to consumers.
        final List<Long> visibleIds = page.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList());
        Assertions.assertTrue(visibleIds.contains(visibleCarId), "Car of non-blocked owner must be browse-visible");
        Assertions.assertFalse(visibleIds.contains(hiddenCarId), "Car of blocked owner must be hidden from the catalog");
    }

    @Test
    void testGetMostRecentCarCardsExcludesCarsOfBlockedOwners() {
        // 1. Arrange
        seedBlockedOwnerCatalogFixture();

        // 2. Act — the recent-cars endpoint owns its own COUNT and must apply the same blocked-owner filter.
        final long browseCount = searchDao.getMostRecentCarCards(0, 10, LocalDate.of(2030, 6, 1), null).getTotalItems();

        // 3. Assert — only the car owned by the non-blocked owner is counted.
        Assertions.assertEquals(1L, browseCount, "Recent-cars total must exclude blocked-owner listings");
    }

    /**
     * Seeds a row in {@code cars} via {@link #jdbcTemplate} so DAO tests do not call the DAO
     * under test in their Arrange. Mirrors the columns {@code CarJpaDao.createCar} would write:
     * {@code status='active'}, {@code created_at}/{@code updated_at} = now (UTC), and the
     * {@code minimum_rental_days} default of 1 from the schema.
     */
    @Test
    void testFindAllCarsPaginatedFiltersByStatus() {
        // 1.Arrange
        final long pausedCarId = seedAdminCatalogWithOnePausedCar();

        // 2.Act
        final Page<Car> page = dao.findAllCarsPaginated(List.of(Car.Status.PAUSED), 0, 10);

        // 3.Assert
        Assertions.assertEquals(List.of(pausedCarId),
                page.getContent().stream().map(Car::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindAllCarsPaginatedCountsOnlyFilteredStatuses() {
        // 1.Arrange
        seedAdminCatalogWithOnePausedCar();

        // 2.Act
        final Page<Car> page = dao.findAllCarsPaginated(List.of(Car.Status.PAUSED), 0, 10);

        // 3.Assert
        Assertions.assertEquals(1L, page.getTotalItems());
    }

    @Test
    void testFindAllCarsPaginatedWithoutStatusesReturnsEveryCar() {
        // 1.Arrange
        seedAdminCatalogWithOnePausedCar();
        final long totalCars = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cars", Long.class);

        // 2.Act
        final Page<Car> page = dao.findAllCarsPaginated(List.of(), 0, 10);

        // 3.Assert
        Assertions.assertEquals(totalCars, page.getTotalItems());
    }

    /** Two active cars and one paused car; returns the paused car's id. */
    private long seedAdminCatalogWithOnePausedCar() {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Fiat", true);
        final long fiatBrandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Fiat");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                fiatBrandId, "Cronos", true, "SEDAN");
        final long cronosModelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Cronos");
        insertCar(ownerId, "FIA001", cronosModelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertCar(ownerId, "FIA002", cronosModelId, 2022, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long pausedCarId = insertCar(
                ownerId, "FIA003", cronosModelId, 2023, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update("UPDATE cars SET status = ? WHERE id = ?", "paused", pausedCarId);
        return pausedCarId;
    }

    private long insertModel(final String brandName, final String modelName) {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", brandName, true);
        final Long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, brandName);
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, modelName, true, "SEDAN");
        return jdbcTemplate.queryForObject("SELECT id FROM car_models WHERE name = ?", Long.class, modelName);
    }

    @Test
    void testFindCarsByModelIdsReturnsOnlyTheCarsOfTheRequestedModels() {
        // 1. Arrange
        final long cronosId = insertModel("Fiat", "Cronos");
        final long kaId = insertModel("Ford", "Ka");
        final long corollaId = insertModel("Toyota", "Corolla");
        final long cronosCarId = insertCar(
                ownerId, "FIA001", cronosId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long kaCarId = insertCar(
                ownerId, "FOR001", kaId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertCar(ownerId, "TOY001", corollaId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final List<Car> cars = dao.findCarsByModelIds(List.of(cronosId, kaId));

        // 3. Assert
        Assertions.assertEquals(
                Set.of(cronosCarId, kaCarId), cars.stream().map(Car::getId).collect(Collectors.toSet()));
    }

    @Test
    void testFindCarsByModelIdsReturnsNoCarsForNoModels() {
        // 1. Arrange
        final long cronosId = insertModel("Fiat", "Cronos");
        insertCar(ownerId, "FIA001", cronosId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final List<Car> cars = dao.findCarsByModelIds(List.of());

        // 3. Assert
        Assertions.assertTrue(cars.isEmpty());
    }

    private long insertCar(
            final long carOwnerId,
            final String plate,
            final long carModelId,
            final int year,
            final Car.Powertrain powertrain,
            final Car.Transmission transmission) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, model_id, manufacture_year, transmission, "
                        + "powertrain, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                carOwnerId,
                plate,
                carModelId,
                year,
                transmission.name(),
                powertrain.name(),
                "active",
                now,
                now);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private long insertRatedCar(final String plate, final long carModelId, final String ratingAvg) {
        final long carId = insertCar(
                ownerId, plate, carModelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update("UPDATE cars SET rating_avg = ? WHERE id = ?",
                ratingAvg == null ? null : new BigDecimal(ratingAvg), carId);
        return carId;
    }

    private static CarSearchCriteria rangeCriteria(final LocalDate from, final LocalDate until) {
        return browseCriteria()
                .availabilityRange(
                        from.atStartOfDay(AppTimezone.WALL_ZONE).toInstant(),
                        until.plusDays(1).atStartOfDay(AppTimezone.WALL_ZONE).toInstant())
                .build();
    }

    private static CarSearchCriteria.Builder browseCriteria() {
        return CarSearchCriteria.builder()
                .browseWallDate(LocalDate.of(2026, 6, 2))
                .page(0)
                .uiPageSize(10);
    }

    private void insertOfferedAvailability(
            final long carId,
            final BigDecimal dayPrice,
            final OffsetDateTime createdAt) {
        insertOfferedAvailability(
                carId,
                LocalDate.of(2026, 8, 1),
                LocalDate.of(2026, 8, 31),
                dayPrice,
                createdAt);
    }

    private void insertOfferedAvailability(
            final long carId,
            final LocalDate startDate,
            final LocalDate endDate,
            final BigDecimal dayPrice,
            final OffsetDateTime createdAt) {
        insertAvailability(carId, startDate, endDate, dayPrice.toPlainString(), "offered", createdAt);
    }

    private void insertAvailability(
            final long carId,
            final LocalDate startDate,
            final LocalDate endDate,
            final String dayPrice,
            final String kind,
            final OffsetDateTime createdAt) {
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, day_price, "
                        + "start_point_street, check_in_time, check_out_time, kind, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                carId,
                startDate,
                endDate,
                new BigDecimal(dayPrice),
                "Belgrano",
                LocalTime.of(10, 0),
                LocalTime.of(18, 0),
                kind,
                createdAt,
                createdAt);
    }

    @Test
    void testGetCarByIdForUpdateRereadsACarAlreadyLoadedInMemory() {
        // 1. Arrange — the car is cached in the persistence context, then the row changes underneath.
        final Car car = loadedActiveCar("LCK001");
        jdbcTemplate.update("UPDATE cars SET status = ? WHERE id = ?", "paused", car.getId());

        // 2. Act
        final Car locked = dao.getCarByIdForUpdate(car.getId()).orElseThrow();

        // 3. Assert — the locking read sees the current row, not the stale cached value.
        Assertions.assertEquals(Car.Status.PAUSED, locked.getStatus());
    }

    /** An ACTIVE car already loaded into the persistence context. */
    private Car loadedActiveCar(final String plate) {
        final long carId = insertCar(
                ownerId, plate, insertModel("Lock" + plate, "Model" + plate),
                2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        return em.find(Car.class, carId);
    }

    @Test
    void testUpdateRatingAvgKeepsAPauseMadeAfterTheCarWasLoaded() {
        // 1. Arrange — the owner paused the car in another request after this one loaded it
        final Car car = loadedActiveCar("LCK009");
        jdbcTemplate.update("UPDATE cars SET status = ? WHERE id = ?", "paused", car.getId());

        // 2. Act
        dao.updateRatingAvg(car.getId(), new BigDecimal("4.50"));
        em.flush();

        // 3. Assert
        Assertions.assertEquals("paused", jdbcTemplate.queryForObject(
                "SELECT status FROM cars WHERE id = ?", String.class, car.getId()));
        Assertions.assertEquals(0, new BigDecimal("4.50").compareTo(jdbcTemplate.queryForObject(
                "SELECT rating_avg FROM cars WHERE id = ?", BigDecimal.class, car.getId())));
    }

    @Test
    void testLockForReservationWriteRereadsAStatusChangedAfterLoading() {
        // 1. Arrange — the owner paused the car in another request after this one loaded it
        final Car car = loadedActiveCar("LCK002");
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE id = ?", car.getId());

        // 2. Act
        dao.lockForReservationWrite(car.getId());

        // 3. Assert — the instance the booking flow re-checks now holds the current status
        Assertions.assertEquals(Car.Status.PAUSED, car.getStatus());
    }

    @Test
    void testUpdateCarStatusIfCurrentComparesAgainstTheCurrentRow() {
        // 1. Arrange — loaded as ACTIVE, but the row is already PAUSED
        final Car car = loadedActiveCar("LCK003");
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE id = ?", car.getId());

        // 2. Act
        final boolean updated = dao.updateCarStatusIfCurrent(car.getId(), Car.Status.LACK_DOC, Car.Status.ACTIVE);

        // 3. Assert — the compare-and-set does not overwrite the pause
        Assertions.assertFalse(updated);
    }

    @Test
    void testTheStatusAnAdminPauseInterruptedIsStored() {
        // 1. Arrange
        final Car car = loadedActiveCar("LCK005");
        car.setStatus(Car.Status.PAUSED);

        // 2. Act
        car.pauseByAdmin();
        em.flush();

        // 3. Assert
        final Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, status_before_admin_pause FROM cars WHERE id = ?", car.getId());
        Assertions.assertEquals("admin_paused", row.get("status"));
        Assertions.assertEquals("paused", row.get("status_before_admin_pause"));
    }

    @Test
    void testGetCarByIdReadsTheStatusAnAdminPauseInterrupted() {
        // 1. Arrange
        final long carId = insertCar(
                ownerId, "LCK006", insertModel("Lock6", "Model6"),
                2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update(
                "UPDATE cars SET status = 'admin_paused', status_before_admin_pause = 'paused' WHERE id = ?", carId);

        // 2. Act
        final Car car = dao.getCarById(carId).orElseThrow();

        // 3. Assert
        Assertions.assertEquals(Optional.of(Car.Status.PAUSED), car.getStatusBeforeAdminPause());
    }

    @Test
    void testLockForReservationWriteKeepsChangesMadeEarlierInTheTransaction() {
        // 1. Arrange — a change not flushed yet (like an admin pause set just before taking the lock again)
        final Car car = loadedActiveCar("LCK004");
        car.setDescription("Edited before the lock");

        // 2. Act
        dao.lockForReservationWrite(car.getId());
        em.flush();

        // 3. Assert — the refresh did not discard it
        Assertions.assertEquals("Edited before the lock", jdbcTemplate.queryForObject(
                "SELECT description FROM cars WHERE id = ?", String.class, car.getId()));
    }

    @Test
    void testFindCarsByOwnerAndStatusesReturnsThemInIdOrder() {
        // 1. Arrange — inserted with the higher id first
        jdbcTemplate.update(
                "INSERT INTO cars (id, owner_id, plate, transmission, powertrain, status) VALUES (?, ?, ?, ?, ?, ?)",
                9002L, ownerId, "ORD002", "MANUAL", "GASOLINE", "lack_doc");
        jdbcTemplate.update(
                "INSERT INTO cars (id, owner_id, plate, transmission, powertrain, status) VALUES (?, ?, ?, ?, ?, ?)",
                9001L, ownerId, "ORD001", "MANUAL", "GASOLINE", "lack_doc");

        // 2. Act
        final List<Car> cars = dao.findCarsByOwnerAndStatuses(ownerId, List.of(Car.Status.LACK_DOC));

        // 3. Assert — a fixed lock order for callers that lock them one by one
        Assertions.assertEquals(List.of(9001L, 9002L), cars.stream().map(Car::getId).toList());
    }

    @Test
    void testFindCarCardsKeepsTheOrderAskedAndPricesWithoutExpiredPeriods() {
        // 1. Arrange — the paused car has nothing left to offer
        final long modelId = insertModel("Toyota", "Corolla");
        final long offeredId = insertCar(
                ownerId, "CRD001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long pausedId = insertCar(
                ownerId, "CRD002", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE id = ?", pausedId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        insertAvailability(offeredId, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), "10.00", "offered", t);
        insertAvailability(offeredId, LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 30), "80.00", "offered", t);
        insertAvailability(pausedId, LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31), "10.00", "offered", t);

        // 2. Act
        final List<CarCard> cards = dao.findCarCards(List.of(pausedId, offeredId));

        // 3. Assert
        Assertions.assertEquals(List.of(pausedId, offeredId), cards.stream().map(CarCard::getCarId).toList());
        Assertions.assertNull(cards.get(0).getDayPrice());
        Assertions.assertEquals(new BigDecimal("80.00"), cards.get(1).getDayPrice());
    }

    @Test
    void testFindCarCardsBringsACarWithoutAModel() {
        // 1. Arrange — an admin rejected its model
        final long carId = insertCar(ownerId, "CRD003", insertModel("Fiat", "Cronos"), 2021,
                Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update("UPDATE cars SET model_id = NULL WHERE id = ?", carId);

        // 2. Act
        final List<CarCard> cards = dao.findCarCards(List.of(carId));

        // 3. Assert
        Assertions.assertEquals(1, cards.size());
        Assertions.assertNull(cards.get(0).getModelId());
        Assertions.assertNull(cards.get(0).getBrandId());
    }

    @Test
    void testFindCarCardsLeavesOutAMissingCar() {
        // 1. Arrange — no car has this id

        // 2. Act
        final List<CarCard> cards = dao.findCarCards(List.of(987654L));

        // 3. Assert
        Assertions.assertTrue(cards.isEmpty());
    }

    @Test
    void testFindCarCardsReturnsNoCardsForNoCars() {
        // 1. Arrange
        insertCar(ownerId, "CRD004", insertModel("Fiat", "Cronos"), 2021,
                Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final List<CarCard> cards = dao.findCarCards(List.of());

        // 3. Assert
        Assertions.assertTrue(cards.isEmpty());
    }

    @Test
    void testExistsByOwnerAndModelFindsADeactivatedCarOfTheModel() {
        // 1. Arrange
        final long modelId = insertModel("Fiat", "Cronos");
        final long carId = insertCar(
                ownerId, "EXM001", modelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated' WHERE id = ?", carId);

        // 2. Act
        final boolean exists = dao.existsByOwnerAndModel(ownerId, modelId);

        // 3. Assert
        Assertions.assertTrue(exists);
    }

    @Test
    void testExistsByOwnerAndModelIgnoresOtherModelsAndOtherOwners() {
        // 1. Arrange — the owner has a car of another model, and someone else one of this model
        final long modelId = insertModel("Fiat", "Cronos");
        final long otherModelId = insertModel("Ford", "Ka");
        insertCar(ownerId, "EXM002", otherModelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertCar(insertOtherOwner(), "EXM003", modelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final boolean exists = dao.existsByOwnerAndModel(ownerId, modelId);

        // 3. Assert
        Assertions.assertFalse(exists);
    }

    @Test
    void testExistsByOwnerAndBrandFindsACarOfAnyModelOfTheBrand() {
        // 1. Arrange
        final long modelId = insertModel("Fiat", "Cronos");
        insertCar(ownerId, "EXB001", modelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final boolean exists = dao.existsByOwnerAndBrand(ownerId, brandIdOf(modelId));

        // 3. Assert
        Assertions.assertTrue(exists);
    }

    @Test
    void testExistsByOwnerAndBrandIgnoresOtherBrandsOtherOwnersAndCarsWithoutAModel() {
        // 1. Arrange
        final long modelId = insertModel("Fiat", "Cronos");
        final long otherModelId = insertModel("Ford", "Ka");
        insertCar(ownerId, "EXB002", otherModelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertCar(insertOtherOwner(), "EXB003", modelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'EXB004', 'MANUAL', 'GASOLINE')",
                ownerId);

        // 2. Act
        final boolean exists = dao.existsByOwnerAndBrand(ownerId, brandIdOf(modelId));

        // 3. Assert
        Assertions.assertFalse(exists);
    }

    private long brandIdOf(final long modelId) {
        return jdbcTemplate.queryForObject("SELECT brand_id FROM car_models WHERE id = ?", Long.class, modelId);
    }

    private long insertOtherOwner() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "other-owner@test.com", "Other", "Owner");
        return jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "other-owner@test.com");
    }
}
