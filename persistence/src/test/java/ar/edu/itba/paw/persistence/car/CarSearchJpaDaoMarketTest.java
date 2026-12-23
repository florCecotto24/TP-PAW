package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;

/** The home rows, the similar cars and the market prices of {@link CarSearchJpaDao}. */
class CarSearchJpaDaoMarketTest extends CarSearchDaoTestSupport {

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
        final Page<CarCard> result = dao.getMostRecentCarCards(0, 10, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
        Assertions.assertEquals(0L, result.getTotalItems());
    }

    @Test
    void testGetMostRecentCarCardsExcludesCarsOfBlockedOwners() {
        // 1. Arrange
        final long visibleCarId = seedBlockedOwnerCatalogFixture();

        // 2. Act
        final Page<CarCard> result = dao.getMostRecentCarCards(0, 10, LocalDate.of(2030, 6, 1));

        // 3. Assert
        Assertions.assertEquals(List.of(visibleCarId), idsOf(result));
        Assertions.assertEquals(1L, result.getTotalItems());
    }

    @Test
    void testGetMostRecentCarCardsBringsTheLastPublishedFirst() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long olderId = insertOfferedCar("COR001", modelId, "100.00");
        final long newerId = insertOfferedCar("COR002", modelId, "100.00");
        publishedAt(olderId, "2026-01-01T10:00:00Z");
        publishedAt(newerId, "2026-02-01T10:00:00Z");

        // 2. Act
        final Page<CarCard> result = dao.getMostRecentCarCards(0, 10, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(List.of(newerId, olderId), idsOf(result));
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
        final Page<CarCard> result = dao.getCheapestCarCards(0, 10, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(List.of(cheapestId, expiredCheapId), idsOf(result));
        Assertions.assertEquals(List.of(new BigDecimal("50.00"), new BigDecimal("80.00")),
                result.getContent().stream().map(CarCard::getDayPrice).collect(Collectors.toList()));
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
                dao.findSimilarCarCards(referenceId, 0, 10, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(List.of(offeredId), idsOf(similar));
        Assertions.assertEquals(1L, similar.getTotalItems());
    }

    @Test
    void testFindSimilarCarCardsIsEmptyForACarWithoutAModel() {
        // 1. Arrange — the reference car lost its model, so it has no type to compare with.
        final long modelId = insertModel("Toyota", "Corolla");
        final long referenceId = insertCar(
                ownerId, "COR001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertOfferedCar("COR002", modelId, "100.00");
        jdbcTemplate.update("UPDATE cars SET model_id = NULL WHERE id = ?", referenceId);

        // 2. Act
        final Page<CarCard> similar =
                dao.findSimilarCarCards(referenceId, 0, 10, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(List.of(), idsOf(similar));
        Assertions.assertEquals(0L, similar.getTotalItems());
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
                dao.findSimilarCarCards(referenceId, 1, 2, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(List.of(similarIds.get(0)), idsOf(secondPage));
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
                dao.findSimilarCarCards(referenceId, 0, 10, LocalDate.of(2026, 6, 2));

        // 3. Assert
        Assertions.assertEquals(1, similar.getContent().size());
        Assertions.assertEquals(Long.valueOf(ownerId), similar.getContent().get(0).getOwnerId());
        Assertions.assertEquals(4, similar.getContent().get(0).getMinimumRentalDays());
        Assertions.assertEquals(Long.valueOf(modelId), similar.getContent().get(0).getModelId());
        Assertions.assertEquals(new BigDecimal("100.00"), similar.getContent().get(0).getDayPrice());
    }

    @Test
    void testFindActiveDayPriceMarketInsightByBrandAndModelAggregatesPerCarMinPrice() {
        // 1. Arrange
        seedCorollaMarketInsightFixture();

        // 2. Act — market stats for Toyota Corolla (two cars, per-car min prices 50 and 120).
        final Optional<CarPriceMarketInsight> market = dao.findActiveDayPriceMarketInsightByBrandAndModel(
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
        final Optional<CarPriceMarketInsight> excludingCorollaA = dao.findActiveDayPriceMarketInsightByBrandAndModel(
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
                dao.findActiveDayPriceMarketInsightByBrandAndModel("Toyota", "Corolla", null);

        // 3. Assert
        final CarPriceMarketInsight insight = market.orElseThrow();
        Assertions.assertEquals(0, new BigDecimal("150.00").compareTo(insight.getAveragePrice()));
        Assertions.assertEquals(0, new BigDecimal("100.00").compareTo(insight.getMinPrice()));
        Assertions.assertEquals(2L, insight.getSampleCount());
    }

    @Test
    void testFindActiveDayPriceMarketInsightByBrandAndModelIsEmptyWithoutOtherCars() {
        // 1. Arrange
        final long onlyCarId = insertOfferedCar("COR001", insertModel("Toyota", "Corolla"), "100.00");

        // 2. Act
        final Optional<CarPriceMarketInsight> market =
                dao.findActiveDayPriceMarketInsightByBrandAndModel("Toyota", "Corolla", onlyCarId);

        // 3. Assert
        Assertions.assertTrue(market.isEmpty());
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
                dao.findActiveDayPricesForBrandModelPairs(List.of("Toyota"), List.of("Corolla"));

        // 3. Assert
        Assertions.assertEquals(List.of(offeredId),
                samples.stream().map(CarModelPriceSample::getCarId).collect(Collectors.toList()));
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

        // 2. Act — one call for both pairs at once.
        final List<CarModelPriceSample> samples =
                dao.findActiveDayPricesForBrandModelPairs(List.of("Toyota", "Ford"), List.of("Corolla", "Ka"));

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
                dao.findActiveDayPricesForBrandModelPairs(List.of(), List.of());

        // 3. Assert
        Assertions.assertTrue(samples.isEmpty());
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
}
