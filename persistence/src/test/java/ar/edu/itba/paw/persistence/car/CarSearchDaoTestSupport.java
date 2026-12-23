package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.persistence.config.TestClock;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

/** The fixtures that the tests of {@link CarSearchJpaDao} share. */
abstract class CarSearchDaoTestSupport extends DaoIntegrationTestSupport {

    @Autowired
    CarSearchDao dao;

    @Autowired
    TestClock clock;

    long ownerId;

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

    /** Two cars that differ only in their owner, one of them blocked; returns the id of the other one. */
    long seedBlockedOwnerCatalogFixture() {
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

    long insertModel(final String brandName, final String modelName) {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", brandName, true);
        final Long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, brandName);
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, modelName, true, "SEDAN");
        return jdbcTemplate.queryForObject("SELECT id FROM car_models WHERE name = ?", Long.class, modelName);
    }

    long insertCar(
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

    long insertOfferedCar(final String plate, final long carModelId, final String dayPrice) {
        final long carId = insertCar(
                ownerId, plate, carModelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertOfferedAvailability(carId, new BigDecimal(dayPrice), OffsetDateTime.parse("2026-04-01T10:00:00Z"));
        return carId;
    }

    void publishedAt(final long carId, final String createdAt) {
        jdbcTemplate.update(
                "UPDATE cars SET created_at = ? WHERE id = ?", OffsetDateTime.parse(createdAt), carId);
    }

    static List<Long> idsOf(final Page<CarCard> page) {
        return page.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList());
    }

    void insertOfferedAvailability(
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

    void insertOfferedAvailability(
            final long carId,
            final LocalDate startDate,
            final LocalDate endDate,
            final BigDecimal dayPrice,
            final OffsetDateTime createdAt) {
        insertAvailability(carId, startDate, endDate, dayPrice.toPlainString(), "offered", createdAt);
    }

    void insertAvailability(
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
