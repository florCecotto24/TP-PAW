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
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.persistence.config.TestClock;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class CarSearchJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private CarSearchDao dao;

    @Autowired
    private TestClock clock;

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
        final Page<CarCard> result = dao.searchCarCards(criteria);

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
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().build());

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
        Assertions.assertEquals(0L, result.getTotalItems());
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
                dao.searchCarCards(browseCriteria().minPrice(new BigDecimal("80.00")).build());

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
                dao.searchCarCards(browseCriteria().neighborhoodIds(List.of(5L)).build());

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
                dao.searchCarCards(browseCriteria().neighborhoodIds(List.of(22L)).build());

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
        final Page<CarCard> result = dao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)));

        // 3. Assert
        Assertions.assertEquals(List.of(), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)));

        // 3. Assert
        Assertions.assertEquals(List.of(carId), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)));

        // 3. Assert
        Assertions.assertEquals(List.of(carId), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 20)));

        // 3. Assert
        Assertions.assertEquals(List.of(), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(rangeCriteria(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 5)));

        // 3. Assert
        Assertions.assertEquals(List.of(), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(found ? List.of(carId) : List.of(), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().flexibleMonth(YearMonth.of(2026, 6)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().flexibleMonth(YearMonth.of(2026, 6)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(carId), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().flexibleMonth(YearMonth.of(2026, 6)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(fitsMinId), idsOf(result));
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
        final Page<CarCard> result = dao.searchCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(1, result.getContent().size());
        Assertions.assertEquals(coversRangeId, result.getContent().get(0).getCarId());
        Assertions.assertEquals(1L, result.getTotalItems());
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
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().minimumRatings(List.of(MinimumRating.FIVE, MinimumRating.FOUR)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(ratedFourId), idsOf(result));
    }

    @Test
    void testSearchCarCardsKeepsTheCarsOfTheAskedTypes() {
        // 1. Arrange
        final long sedanId = insertOfferedCar("COR001", insertModel("Toyota", "Corolla"), "100.00");
        final long pickupModelId = insertModel("Ford", "Ranger");
        jdbcTemplate.update("UPDATE car_models SET type = 'PICKUP' WHERE id = ?", pickupModelId);
        insertOfferedCar("RAN001", pickupModelId, "100.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().carTypes(List.of(Car.Type.SEDAN, Car.Type.SUV)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(sedanId), idsOf(result));
    }

    @Test
    void testSearchCarCardsKeepsTheCarsWithTheAskedTransmission() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long automaticId = insertOfferedCar("COR001", modelId, "100.00");
        jdbcTemplate.update("UPDATE cars SET transmission = 'AUTOMATIC' WHERE id = ?", automaticId);
        insertOfferedCar("COR002", modelId, "100.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().transmissions(List.of(Car.Transmission.AUTOMATIC)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(automaticId), idsOf(result));
    }

    @Test
    void testSearchCarCardsKeepsTheCarsWithTheAskedPowertrains() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long hybridId = insertOfferedCar("COR001", modelId, "100.00");
        jdbcTemplate.update("UPDATE cars SET powertrain = 'HYBRID' WHERE id = ?", hybridId);
        insertOfferedCar("COR002", modelId, "100.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().powertrains(List.of(Car.Powertrain.HYBRID, Car.Powertrain.ELECTRIC)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(hybridId), idsOf(result));
    }

    @Test
    void testSearchCarCardsKeepsTheCarsFromTheMinimumPriceUp() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        insertOfferedCar("COR001", modelId, "79.99");
        final long atTheMinimumId = insertOfferedCar("COR002", modelId, "80.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().minPrice(new BigDecimal("80.00")).build());

        // 3. Assert
        Assertions.assertEquals(List.of(atTheMinimumId), idsOf(result));
    }

    @Test
    void testSearchCarCardsKeepsTheCarsUpToTheMaximumPrice() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long atTheMaximumId = insertOfferedCar("COR001", modelId, "80.00");
        insertOfferedCar("COR002", modelId, "80.01");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().maxPrice(new BigDecimal("80.00")).build());

        // 3. Assert
        Assertions.assertEquals(List.of(atTheMaximumId), idsOf(result));
    }

    @Test
    void testSearchCarCardsKeepsTheCarsThatMeetInTheAskedNeighborhood() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long belgranoId = insertOfferedCar("COR001", modelId, "100.00");
        jdbcTemplate.update("UPDATE car_availability SET neighborhood_id = 5 WHERE car_id = ?", belgranoId);
        final long palermoId = insertOfferedCar("COR002", modelId, "100.00");
        jdbcTemplate.update("UPDATE car_availability SET neighborhood_id = 22 WHERE car_id = ?", palermoId);

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().neighborhoodIds(List.of(5L)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(belgranoId), idsOf(result));
    }

    @ParameterizedTest
    @ValueSource(strings = {"toyota", "COROL", "roof rack", "belgrano 742"})
    void testSearchCarCardsFindsTheTextInTheBrandModelDescriptionAndStreet(final String query) {
        // 1. Arrange
        final long corollaId = insertOfferedCar("COR001", insertModel("Toyota", "Corolla"), "100.00");
        jdbcTemplate.update("UPDATE cars SET description = 'With a Roof Rack' WHERE id = ?", corollaId);
        jdbcTemplate.update("UPDATE car_availability SET start_point_number = '742' WHERE car_id = ?", corollaId);
        insertOfferedCar("KA0001", insertModel("Ford", "Ka"), "100.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().query(query).build());

        // 3. Assert
        Assertions.assertEquals(List.of(corollaId), idsOf(result));
    }

    @Test
    void testSearchCarCardsReadsAPercentSignInTheTextLiterally() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long percentId = insertOfferedCar("COR001", modelId, "100.00");
        jdbcTemplate.update("UPDATE cars SET description = '100% electric' WHERE id = ?", percentId);
        insertOfferedCar("COR002", modelId, "100.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().query("%").build());

        // 3. Assert
        Assertions.assertEquals(List.of(percentId), idsOf(result));
    }

    @Test
    void testSearchCarCardsLeavesOutTheCarsOfTheExcludedOwner() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        insertOfferedCar("COR001", modelId, "100.00");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "other-owner@test.com", "Other", "Owner");
        final long otherOwnerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "other-owner@test.com");
        final long otherCarId = insertOfferedCar("COR002", modelId, "100.00");
        jdbcTemplate.update("UPDATE cars SET owner_id = ? WHERE id = ?", otherOwnerId, otherCarId);

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().excludeOwnerUserId(ownerId).build());

        // 3. Assert
        Assertions.assertEquals(List.of(otherCarId), idsOf(result));
    }

    @ParameterizedTest
    @CsvSource({"BELOW_MARKET, 50.00", "AT_MARKET, 100.00", "ABOVE_MARKET, 150.00"})
    void testSearchCarCardsKeepsTheCarsOfTheAskedMarketBand(
            final PriceMarketPosition position, final BigDecimal expectedPrice) {
        // 1. Arrange — the average of the other two is 125.00, 100.00 and 75.00.
        final long modelId = insertModel("Toyota", "Corolla");
        insertOfferedCar("COR001", modelId, "50.00");
        insertOfferedCar("COR002", modelId, "100.00");
        insertOfferedCar("COR003", modelId, "150.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().priceMarketPositions(List.of(position)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(expectedPrice),
                result.getContent().stream().map(CarCard::getDayPrice).collect(Collectors.toList()));
    }

    @Test
    void testSearchCarCardsByMarketBandLeavesOutACarWithOneComparableCar() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        insertOfferedCar("COR001", modelId, "50.00");
        insertOfferedCar("COR002", modelId, "100.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().priceMarketPositions(List.of(PriceMarketPosition.BELOW_MARKET)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(), idsOf(result));
    }

    @ParameterizedTest
    @CsvSource({
            "pending, false",
            "accepted, false",
            "started, false",
            "cancelled_by_rider, true",
            "finished, true"
    })
    void testSearchCarCardsByDatesHidesACarWithAnActiveReservationInTheRange(
            final String reservationStatus, final boolean found) {
        // 1. Arrange
        final long carId = insertOfferedCar("COR001", insertModel("Toyota", "Corolla"), "100.00");
        final OffsetDateTime createdAt = OffsetDateTime.parse("2026-05-01T10:00:00Z");
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                ownerId, carId, OffsetDateTime.parse("2026-08-12T13:00:00Z"),
                OffsetDateTime.parse("2026-08-14T21:00:00Z"), reservationStatus, createdAt, createdAt);

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                rangeCriteria(LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 20)));

        // 3. Assert
        Assertions.assertEquals(found ? List.of(carId) : List.of(), idsOf(result));
    }

    @ParameterizedTest
    @CsvSource({
            "name, asc, A3 Cronos Ka",
            "name, desc, Ka Cronos A3",
            "price, asc, Cronos Ka A3",
            "price, desc, A3 Ka Cronos",
            "rating, asc, Ka Cronos A3",
            "rating, desc, Cronos Ka A3",
            "date, asc, Ka A3 Cronos",
            "date, desc, Cronos A3 Ka"
    })
    void testSearchCarCardsOrdersByTheAskedColumn(
            final String sortBy, final String sortDirection, final String expectedModels) {
        // 1. Arrange — the A3 has no rating, so it goes last in both directions.
        final long audiId = insertOfferedCar("AUD001", insertModel("Audi", "A3"), "300.00");
        final long cronosId = insertOfferedCar("FIA001", insertModel("Fiat", "Cronos"), "100.00");
        final long kaId = insertOfferedCar("FOR001", insertModel("Ford", "Ka"), "200.00");
        jdbcTemplate.update("UPDATE cars SET rating_avg = 4.50 WHERE id = ?", cronosId);
        jdbcTemplate.update("UPDATE cars SET rating_avg = 3.50 WHERE id = ?", kaId);
        publishedAt(kaId, "2026-01-01T10:00:00Z");
        publishedAt(audiId, "2026-02-01T10:00:00Z");
        publishedAt(cronosId, "2026-03-01T10:00:00Z");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().sortBy(sortBy).sortDirection(sortDirection).build());

        // 3. Assert
        Assertions.assertEquals(expectedModels,
                result.getContent().stream().map(CarCard::getModel).collect(Collectors.joining(" ")));
    }

    @Test
    void testSearchCarCardsBringsTheSecondPageInOrderAndTheTotalOfTheFilter() {
        // 1. Arrange — published in another order than their price, and the last one is over the maximum.
        final long modelId = insertModel("Toyota", "Corolla");
        final long fourthId = insertOfferedCar("COR004", modelId, "40.00");
        insertOfferedCar("COR001", modelId, "10.00");
        final long thirdId = insertOfferedCar("COR003", modelId, "30.00");
        insertOfferedCar("COR005", modelId, "50.00");
        insertOfferedCar("COR002", modelId, "20.00");
        insertOfferedCar("COR006", modelId, "60.00");

        // 2. Act
        final Page<CarCard> secondPage = dao.searchCarCards(browseCriteria()
                .maxPrice(new BigDecimal("50.00")).sortBy("price").sortDirection("asc")
                .page(1).uiPageSize(2)
                .build());

        // 3. Assert
        Assertions.assertEquals(List.of(thirdId, fourthId), idsOf(secondPage));
        Assertions.assertEquals(5L, secondPage.getTotalItems());
    }

    @Test
    void testSearchCarCardsExcludesCarsOfBlockedOwners() {
        // 1. Arrange
        final long visibleCarId = seedBlockedOwnerCatalogFixture();
        final CarSearchCriteria criteria = browseCriteria().browseWallDate(LocalDate.of(2030, 6, 1)).build();

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(visibleCarId), idsOf(result));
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
        final Page<CarCard> result = dao.getMostRecentCarCards(0, 10, LocalDate.of(2026, 6, 2), null);

        // 3. Assert
        Assertions.assertTrue(result.getContent().isEmpty());
        Assertions.assertEquals(0L, result.getTotalItems());
    }

    @Test
    void testGetMostRecentCarCardsExcludesCarsOfBlockedOwners() {
        // 1. Arrange
        final long visibleCarId = seedBlockedOwnerCatalogFixture();

        // 2. Act
        final Page<CarCard> result = dao.getMostRecentCarCards(0, 10, LocalDate.of(2030, 6, 1), null);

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
        final Page<CarCard> result = dao.getMostRecentCarCards(0, 10, LocalDate.of(2026, 6, 2), null);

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
        final Page<CarCard> result = dao.getCheapestCarCards(0, 10, LocalDate.of(2026, 6, 2), null);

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
        Assertions.assertFalse(similar.getContent().get(0).isModelPendingValidation());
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

    /** Two cars that differ only in their owner, one of them blocked; returns the id of the other one. */
    private long seedBlockedOwnerCatalogFixture() {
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

        return visibleCarId;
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

    private long insertOfferedCar(final String plate, final long carModelId, final String dayPrice) {
        final long carId = insertCar(
                ownerId, plate, carModelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertOfferedAvailability(carId, new BigDecimal(dayPrice), OffsetDateTime.parse("2026-04-01T10:00:00Z"));
        return carId;
    }

    private void publishedAt(final long carId, final String createdAt) {
        jdbcTemplate.update(
                "UPDATE cars SET created_at = ? WHERE id = ?", OffsetDateTime.parse(createdAt), carId);
    }

    private static List<Long> idsOf(final Page<CarCard> page) {
        return page.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList());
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
}
