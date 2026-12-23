package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.hibernate.Hibernate;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.models.util.search.SortOrder;
import ar.edu.itba.paw.persistence.car.CarDao;
import ar.edu.itba.paw.persistence.config.TestClock;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

/** Car JPA mapping for status, description, timestamps, and rating columns. */
class CarJpaDaoTest extends DaoIntegrationTestSupport {

    private static final Instant TODAY = Instant.parse("2026-06-01T15:00:00Z");

    @Autowired
    private CarDao dao;

    @Autowired
    private TestClock clock;

    @PersistenceContext
    private EntityManager em;

    private long ownerId;

    @BeforeEach
    void fixToday() {
        clock.fixAt(TODAY);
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
        Assertions.assertEquals(TODAY, createdAt.toInstant());
        Assertions.assertEquals(TODAY, updatedAt.toInstant());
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
    void testUpdateModelLinksTheCarToThatModel() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "MOD001", insertModel("Fiat", "Cronos"),
                2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long chosenId = insertModel("Ford", "Ka");

        // 2. Act
        dao.updateModel(carId, chosenId);

        // 3. Assert
        Assertions.assertEquals(chosenId, jdbcTemplate.queryForObject(
                "SELECT model_id FROM cars WHERE id = ?", Long.class, carId));
        Assertions.assertEquals(TODAY, jdbcTemplate.queryForObject(
                "SELECT updated_at FROM cars WHERE id = ?", OffsetDateTime.class, carId).toInstant());
    }

    @Test
    void testUpdateModelFailsRightAwayWithAModelThatNoLongerExists() {
        // 1. Arrange
        final long carId = insertCar(ownerId, "MOD002", insertModel("Fiat", "Cronos"),
                2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final DataIntegrityViolationException thrown =
                Assertions.assertThrows(DataIntegrityViolationException.class, () -> dao.updateModel(carId, 999_999L));

        // 3. Assert
        final ConstraintViolationException violation =
                Assertions.assertInstanceOf(ConstraintViolationException.class, thrown.getCause());
        Assertions.assertEquals("23503", violation.getSQLState());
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
                .carStatusFilters(List.of(Car.Status.ACTIVE))
                .sortOrder(SortOrder.NEWEST)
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
                .page(0).pageSize(10).sortOrder(SortOrder.PRICE_ASC).prioritizeRefundPending(true).build();

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(offeredId, expiredId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
        Assertions.assertEquals(new BigDecimal("80.00"), result.getContent().get(0).getDayPrice());
        Assertions.assertNull(result.getContent().get(1).getDayPrice());
        Assertions.assertEquals(2L, result.getTotalItems());
    }

    @ParameterizedTest
    @ValueSource(strings = {"toyota", "COROL", "toyota corolla"})
    void testGetOwnerCarCardsFindsTheTextInTheBrandAndTheModel(final String query) {
        // 1. Arrange
        final long corollaId = insertCar(ownerId, "COR001", insertModel("Toyota", "Corolla"), 2020,
                Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertCar(ownerId, "KA0001", insertModel("Ford", "Ka"), 2020,
                Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(ownerId)
                .page(0).pageSize(10).textQuery(query).build();

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(corollaId),
                result.getContent().stream().map(CarCard::getCarId).collect(Collectors.toList()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled_by_rider", "cancelled_by_owner", "cancelled_by_admin"})
    void testGetOwnerCarCardsPutTheCarOwingARefundFirst(final String status) {
        // 1. Arrange — by id alone the other car would go first
        final long modelId = insertModel("Toyota", "Corolla");
        final long settledId = insertCar(
                ownerId, "AAA001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long owingId = insertCar(
                ownerId, "BBB001", modelId, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        insertRefundOwed(owingId, status);

        // 2. Act
        final Page<CarCard> result = dao.getOwnerCarCards(OwnerCarSearchCriteria.builderFor(ownerId)
                .page(0).pageSize(10).sortOrder(SortOrder.OLDEST).prioritizeRefundPending(true).build());

        // 3. Assert
        Assertions.assertEquals(List.of(owingId, settledId),
                result.getContent().stream().map(CarCard::getCarId).toList());
    }

    private void insertRefundOwed(final long carId, final String status) {
        final OffsetDateTime at = OffsetDateTime.parse("2026-05-01T10:00:00Z");
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at,"
                        + " payment_refund_required) VALUES (?, ?, ?, ?, ?, ?, ?, TRUE)",
                ownerId, carId, at.plusDays(10), at.plusDays(12), status, at, at);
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
                .carStatusFilters(List.of(Car.Status.ACTIVE))
                .textQuery("corolla")
                .carTypes(List.of(Car.Type.SEDAN))
                .transmissions(List.of(Car.Transmission.MANUAL))
                .powertrains(List.of(Car.Powertrain.GASOLINE))
                .sortOrder(SortOrder.NAME_ASC)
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
    void testFindCarsByModelIdsReturnsTheCarsInIdOrder() {
        // 1. Arrange
        final long cronosId = insertModel("Fiat", "Cronos");
        final long kaId = insertModel("Ford", "Ka");
        final long firstId = insertCar(
                ownerId, "FOR001", kaId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long secondId = insertCar(
                ownerId, "FIA001", cronosId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long thirdId = insertCar(
                ownerId, "FOR002", kaId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final List<Car> cars = dao.findCarsByModelIds(List.of(cronosId, kaId));

        // 3. Assert
        Assertions.assertEquals(List.of(firstId, secondId, thirdId), cars.stream().map(Car::getId).toList());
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

    @Test
    void testGetCarByIdForUpdateKeepsTheOwnerLoadedByFindCarsByModelIds() {
        // 1. Arrange — approving or rejecting a model lists its cars, locks them and then mails each owner
        final long modelId = insertModel("Fiat", "Cronos");
        insertCar(ownerId, "LCK010", modelId, 2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
        final long carId = dao.findCarsByModelIds(List.of(modelId)).get(0).getId();

        // 2. Act
        final Car locked = dao.getCarByIdForUpdate(carId).orElseThrow();

        // 3. Assert — an owner left as an unloaded proxy would cost one query per car
        Assertions.assertTrue(Hibernate.isInitialized(locked.getOwner()));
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
        em.flush();

        // 3. Assert — the compare-and-set does not overwrite the pause
        Assertions.assertFalse(updated);
        Assertions.assertEquals("paused", jdbcTemplate.queryForObject(
                "SELECT status FROM cars WHERE id = ?", String.class, car.getId()));
    }

    @Test
    void testUpdateCarStatusIfCurrentStoresTheNewStatusWhenTheRowHasTheExpectedOne() {
        // 1. Arrange
        final long carId = insertCar(
                ownerId, "LCK007", insertModel("Fiat", "Cronos"),
                2021, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);

        // 2. Act
        final boolean updated = dao.updateCarStatusIfCurrent(carId, Car.Status.LACK_DOC, Car.Status.ACTIVE);
        em.flush();

        // 3. Assert
        Assertions.assertTrue(updated);
        Assertions.assertEquals("lack_doc", jdbcTemplate.queryForObject(
                "SELECT status FROM cars WHERE id = ?", String.class, carId));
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
    @Test
    void testSetCarStatusPersistsTheStatus() {
        // 1.Arrange
        final long carId = insertOwnedCar("STAT01");

        // 2.Act
        dao.setCarStatus(carId, Car.Status.PAUSED);
        em.flush();

        // 3.Assert
        Assertions.assertEquals("paused", jdbcTemplate.queryForObject(
                "SELECT status FROM cars WHERE id = ?", String.class, carId));
    }

    @Test
    void testUpdateInsuranceDocumentPersistsTheFile() {
        // 1.Arrange
        final long carId = insertOwnedCar("INSU01");
        final long fileId = insertInsuranceFile();

        // 2.Act
        dao.updateInsuranceDocument(carId, fileId);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(fileId, jdbcTemplate.queryForObject(
                "SELECT insurance_file_id FROM cars WHERE id = ?", Long.class, carId));
    }

    @Test
    void testClearInsuranceDocumentRemovesTheFile() {
        // 1.Arrange
        final long carId = insertOwnedCar("INSU02");
        jdbcTemplate.update("UPDATE cars SET insurance_file_id = ? WHERE id = ?", insertInsuranceFile(), carId);

        // 2.Act
        dao.clearInsuranceDocument(carId);
        em.flush();

        // 3.Assert
        Assertions.assertNull(jdbcTemplate.queryForObject(
                "SELECT insurance_file_id FROM cars WHERE id = ?", Long.class, carId));
    }

    @Test
    void testExistsByOwnerAndPlateFindsTheOwnersCar() {
        // 1.Arrange
        insertOwnedCar("PLAT01");

        // 2.Act / 3.Assert
        Assertions.assertTrue(dao.existsByOwnerAndPlate(ownerId, "PLAT01"));
    }

    @Test
    void testExistsByOwnerAndPlateIgnoresACarOfSomeoneElse() {
        // 1.Arrange
        insertOwnedCar("PLAT02");
        final long otherOwnerId = insertOtherOwner();

        // 2.Act / 3.Assert
        Assertions.assertFalse(dao.existsByOwnerAndPlate(otherOwnerId, "PLAT02"));
    }

    @Test
    void testFindCarIdsByStatusAfterReadsTheNextCarsOfThatStatusById() {
        // 1.Arrange
        final long firstId = insertOwnedCar("PAGE01");
        final long secondId = insertOwnedCar("PAGE02");
        final long pausedId = insertOwnedCar("PAGE03");
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE id = ?", pausedId);
        final long lastId = insertOwnedCar("PAGE04");
        insertOwnedCar("PAGE05");

        // 2.Act
        final List<Long> ids = dao.findCarIdsByStatusAfter(Car.Status.ACTIVE, firstId, 2);

        // 3.Assert
        Assertions.assertEquals(List.of(secondId, lastId), ids);
    }

    private long insertOwnedCar(final String plate) {
        return insertCar(
                ownerId, plate, insertModel("Brand " + plate, "Model " + plate), 2020,
                Car.Powertrain.GASOLINE, Car.Transmission.MANUAL);
    }

    private long insertInsuranceFile() {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at)"
                        + " VALUES (?, 'insurance.pdf', 'application/pdf', ?, 1, CURRENT_TIMESTAMP)",
                ownerId, new byte[] {1});
        return jdbcTemplate.queryForObject(
                "SELECT id FROM stored_files WHERE file_name = 'insurance.pdf'", Long.class);
    }
}
