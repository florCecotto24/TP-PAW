package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.SortOrder;
import ar.edu.itba.paw.models.util.time.AppTimezone;

class CarSearchJpaDaoTest extends CarSearchDaoTestSupport {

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
                .sortOrder(SortOrder.NEWEST)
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
                .sortOrder(SortOrder.NEWEST)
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
    @ValueSource(strings = {"toyota", "COROL", "toyota corolla", "roof rack", "cabildo"})
    void testSearchCarCardsFindsTheTextInTheBrandModelDescriptionAndStreet(final String query) {
        // 1. Arrange
        final long corollaId = insertOfferedCar("COR001", insertModel("Toyota", "Corolla"), "100.00");
        jdbcTemplate.update("UPDATE cars SET description = 'With a Roof Rack' WHERE id = ?", corollaId);
        jdbcTemplate.update("UPDATE car_availability SET start_point_street = 'Cabildo' WHERE car_id = ?", corollaId);
        insertOfferedCar("KA0001", insertModel("Ford", "Ka"), "100.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().query(query).build());

        // 3. Assert
        Assertions.assertEquals(List.of(corollaId), idsOf(result));
    }

    @Test
    void testSearchCarCardsFindsTheCarsThatMeetInTheNeighborhoodTheTextNames() {
        // 1. Arrange
        final long modelId = insertModel("Toyota", "Corolla");
        final long palermoId = insertOfferedCar("COR001", modelId, "100.00");
        jdbcTemplate.update("UPDATE car_availability SET neighborhood_id = 22 WHERE car_id = ?", palermoId);
        final long belgranoId = insertOfferedCar("COR002", modelId, "100.00");
        jdbcTemplate.update("UPDATE car_availability SET neighborhood_id = 5 WHERE car_id = ?", belgranoId);

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().query("palermo").queryNeighborhoodIds(List.of(22L)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(palermoId), idsOf(result));
    }

    @Test
    void testSearchCarCardsKeepsTheAskedNeighborhoodWhenTheTextNamesAnother() {
        // 1. Arrange — both cars match "palermo", one by its street and the other by its neighborhood
        final long modelId = insertModel("Toyota", "Corolla");
        final long belgranoId = insertOfferedCar("COR001", modelId, "100.00");
        jdbcTemplate.update("UPDATE car_availability SET neighborhood_id = 5, start_point_street = 'Palermo' "
                + "WHERE car_id = ?", belgranoId);
        final long palermoId = insertOfferedCar("COR002", modelId, "100.00");
        jdbcTemplate.update("UPDATE car_availability SET neighborhood_id = 22 WHERE car_id = ?", palermoId);

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria()
                .query("palermo").queryNeighborhoodIds(List.of(22L)).neighborhoodIds(List.of(5L)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(belgranoId), idsOf(result));
    }

    @ParameterizedTest
    @ValueSource(strings = {"belgrano 742", "belgrano 7", "742"})
    void testSearchCarCardsDoesNotFindACarByItsStreetNumber(final String query) {
        // 1. Arrange
        final long carId = insertOfferedCar("COR001", insertModel("Toyota", "Corolla"), "100.00");
        jdbcTemplate.update("UPDATE car_availability SET start_point_number = '742' WHERE car_id = ?", carId);

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(browseCriteria().query(query).build());

        // 3. Assert
        Assertions.assertEquals(List.of(), idsOf(result));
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
    void testSearchCarCardsByMarketBandComparesWithThePeerAverageInCents() {
        // 1. Arrange — the other three average 99.996..., which the badge shows and compares as 100.00.
        final long modelId = insertModel("Toyota", "Corolla");
        final long cheapId = insertOfferedCar("COR001", modelId, "90.00");
        insertOfferedCar("COR002", modelId, "99.99");
        insertOfferedCar("COR003", modelId, "100.00");
        insertOfferedCar("COR004", modelId, "100.00");

        // 2. Act
        final Page<CarCard> result = dao.searchCarCards(
                browseCriteria().priceMarketPositions(List.of(PriceMarketPosition.BELOW_MARKET)).build());

        // 3. Assert
        Assertions.assertEquals(List.of(cheapId), idsOf(result));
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
            "NAME_ASC, A3 Cronos Ka",
            "PRICE_ASC, Cronos Ka A3",
            "PRICE_DESC, A3 Ka Cronos",
            "RATING_DESC, Cronos Ka A3",
            "OLDEST, Ka A3 Cronos",
            "NEWEST, Cronos A3 Ka"
    })
    void testSearchCarCardsOrdersByTheAskedColumn(
            final SortOrder sortOrder, final String expectedModels) {
        // 1. Arrange — the A3 has no rating, so it goes last when ordering by rating.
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
                browseCriteria().sortOrder(sortOrder).build());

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
                .maxPrice(new BigDecimal("50.00")).sortOrder(SortOrder.PRICE_ASC)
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
}
