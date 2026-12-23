package ar.edu.itba.paw.persistence.review;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.PersistenceUnitUtil;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;
import ar.edu.itba.paw.models.domain.review.Review;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

class ReviewJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private ReviewDao dao;

    @PersistenceContext
    private EntityManager em;

    private long ownerId;
    private long riderId;
    private long otherRiderId;
    private long modelId;

    @BeforeEach
    void seedFixture() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "rv-owner@test.com", "Owner", "Test");
        ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "rv-owner@test.com");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "rv-rider@test.com", "Alice", "Rider");
        riderId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "rv-rider@test.com");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "rv-rider2@test.com", "Bob", "Other");
        otherRiderId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "rv-rider2@test.com");

        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "Honda", true);
        final Long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "Honda");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "Civic", true, "SEDAN");
        modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "Civic");
    }

    // ----- Fixture helpers (jdbc-only: never call into the DAO under test) -------------------

    private long insertCar(final String plate) {
        return insertCar(plate, ownerId);
    }

    private long insertCar(final String plate, final long carOwnerId) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        // The Car entity persists Powertrain/Transmission as STRING (uppercase). The JPA hydration
        // path used by findPublicReviewsForCar fails if the stored value does not match the enum name.
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, model_id, plate, powertrain, transmission, status, created_at, updated_at, minimum_rental_days) "
                        + "VALUES (?, ?, ?, 'GASOLINE', 'MANUAL', 'active', ?, ?, 1)",
                carOwnerId, modelId, plate, Timestamp.from(now.toInstant()), Timestamp.from(now.toInstant()));
        return jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private long insertFinishedReservation(final long carId, final long aRiderId) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, total_price, created_at, updated_at, car_returned) "
                        + "VALUES (?, ?, ?, ?, 'finished', 100.00, ?, ?, TRUE)",
                aRiderId, carId,
                Timestamp.from(now.minusDays(5).toInstant()),
                Timestamp.from(now.minusDays(1).toInstant()),
                Timestamp.from(now.minusDays(6).toInstant()),
                Timestamp.from(now.toInstant()));
        // MAX(id) returns the just-inserted row deterministically; ORDER BY created_at can tie
        // when multiple inserts share the same timestamp, which produced flaky duplicates.
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM reservations", Long.class);
    }

    private void insertRiderReview(
            final long reservationId, final long carId, final Integer rating, final String comment,
            final OffsetDateTime createdAt) {
        jdbcTemplate.update(
                "INSERT INTO reviews (reservation_id, made_by_rider, car_id, created_at, rating, comment) "
                        + "VALUES (?, TRUE, ?, ?, ?, ?)",
                reservationId, carId, Timestamp.from(createdAt.toInstant()), rating, comment);
    }

    /** Owner-authored review of the rider ({@code made_by_rider = FALSE}). */
    private void insertOwnerReview(
            final long reservationId, final long carId, final Integer rating, final String comment,
            final OffsetDateTime createdAt) {
        jdbcTemplate.update(
                "INSERT INTO reviews (reservation_id, made_by_rider, car_id, created_at, rating, comment) "
                        + "VALUES (?, FALSE, ?, ?, ?, ?)",
                reservationId, carId, Timestamp.from(createdAt.toInstant()), rating, comment);
    }

    private void attachImage(final long reviewId) {
        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES (?, 'image/png', ?)",
                "review-" + reviewId + ".png", new byte[] {1, 2, 3});
        final Long imageId = jdbcTemplate.queryForObject(
                "SELECT id FROM images WHERE image_name = ?", Long.class, "review-" + reviewId + ".png");
        jdbcTemplate.update("UPDATE reviews SET image_id = ? WHERE id = ?", imageId, reviewId);
    }

    private long reviewIdFor(final long reservationId, final boolean madeByRider) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM reviews WHERE reservation_id = ? AND made_by_rider = ?",
                Long.class, reservationId, madeByRider);
    }

    // ----- Tests -----------------------------------------------------------------------------

    @Test
    void testFindPublicReviewsReturnsOnlyRatedReviewsNewestFirst() {
        // 1.Arrange
        final long carId = insertCar("PUB001");
        final long olderReservation = insertFinishedReservation(carId, riderId);
        final long newerReservation = insertFinishedReservation(carId, otherRiderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertRiderReview(olderReservation, carId, 4, "older", t);
        insertOwnerReview(olderReservation, carId, 5, "owner side", t.plusHours(1));
        insertRiderReview(newerReservation, carId, null, "omitted", t.plusHours(2));

        // 2.Act
        final Page<Review> page = dao.findPublicReviews(0, 10);

        // 3.Assert
        Assertions.assertEquals(
                List.of(reviewIdFor(olderReservation, false), reviewIdFor(olderReservation, true)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindPublicReviewsKnowsTheImageWithoutReadingItsBytes() {
        // 1.Arrange
        final long carId = insertCar("PUBIMG1");
        final long reservationId = insertFinishedReservation(carId, riderId);
        insertRiderReview(reservationId, carId, 5, "with photo", OffsetDateTime.parse("2026-07-01T10:00:00Z"));
        attachImage(reviewIdFor(reservationId, true));

        // 2.Act
        final Review review = dao.findPublicReviews(0, 10).getContent().get(0);

        // 3.Assert
        final PersistenceUnitUtil loaded = em.getEntityManagerFactory().getPersistenceUnitUtil();
        Assertions.assertTrue(review.getImage().isPresent());
        Assertions.assertFalse(loaded.isLoaded(review, "image"));
    }

    @Test
    void testFindPublicReviewsCountsOnlyRatedReviews() {
        // 1.Arrange
        final long carId = insertCar("PUB002");
        final long reservationId = insertFinishedReservation(carId, riderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T10:00:00Z");
        insertRiderReview(reservationId, carId, 3, "rated", t);
        insertOwnerReview(reservationId, carId, null, "unrated", t.plusHours(1));
        final long expected = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM reviews WHERE rating IS NOT NULL", Long.class);

        // 2.Act
        final Page<Review> page = dao.findPublicReviews(0, 10);

        // 3.Assert
        Assertions.assertEquals(expected, page.getTotalItems());
    }

    @Test
    void testFindAverageRatingForCarExcludesOwnerToRiderReviews() {
        // 1. Arrange — rider rates car 5; owner rates rider 1. Car avg must stay 5.00.
        final long carId = insertCar("REV062");
        final long resRider = insertFinishedReservation(carId, riderId);
        final long resOwner = insertFinishedReservation(carId, otherRiderId);
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        insertRiderReview(resRider, carId, 5, "Great car", now.minusHours(1));
        insertOwnerReview(resOwner, carId, 1, "Bad rider", now);

        // 2. Act
        final BigDecimal avg = dao.findAverageRatingForCar(carId).orElseThrow();

        // 3. Assert
        Assertions.assertEquals(0, new BigDecimal("5.00").compareTo(avg));
    }

    @Test
    void testFindByIdReturnsHydratedReviewMatchingItsOwnSurrogateId() {
        // 1. Arrange
        final long carId = insertCar("REV100");
        final long reservationId = insertFinishedReservation(carId, riderId);
        insertRiderReview(reservationId, carId, 5, "Great trip", OffsetDateTime.now(ZoneOffset.UTC));
        final long reviewId = reviewIdFor(reservationId, true);

        // 2. Act
        final Optional<Review> found = dao.findById(reviewId);

        // 3. Assert
        Assertions.assertTrue(found.isPresent());
        Assertions.assertEquals(reviewId, found.get().getId());
        Assertions.assertEquals(reservationId, found.get().getReservationId());
        Assertions.assertTrue(found.get().isMadeByRider());
        Assertions.assertEquals("Great trip", found.get().getComment().orElse(null));
    }

    @Test
    void testFindByIdReturnsEmptyForUnknownId() {
        // 1. Arrange / 2. Act
        final Optional<Review> found = dao.findById(Long.MAX_VALUE);

        // 3. Assert
        Assertions.assertTrue(found.isEmpty());
    }

    @Test
    void testInsertReviewPersistsRatingCommentAndMadeByRider() {
        // 1.Arrange
        final long carId = insertCar("REV120");
        final long reservationId = insertFinishedReservation(carId, riderId);

        // 2.Act
        dao.insertReview(reservationId, true, 5, "Excellent trip", null);
        em.flush();

        // 3.Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT made_by_rider FROM reviews WHERE reservation_id = ?", Boolean.class, reservationId));
        Assertions.assertEquals(5, jdbcTemplate.queryForObject(
                "SELECT rating FROM reviews WHERE reservation_id = ?", Integer.class, reservationId));
        Assertions.assertEquals("Excellent trip", jdbcTemplate.queryForObject(
                "SELECT comment FROM reviews WHERE reservation_id = ?", String.class, reservationId));
        Assertions.assertEquals(carId, jdbcTemplate.queryForObject(
                "SELECT car_id FROM reviews WHERE reservation_id = ?", Long.class, reservationId));
    }

    @Test
    void testExistsReviewReturnsTrueForSeededRiderReview() {
        // 1.Arrange — JDBC seed; Act only exercises the read under test.
        final long carId = insertCar("REV121");
        final long reservationId = insertFinishedReservation(carId, riderId);
        insertRiderReview(reservationId, carId, 5, "Seeded", OffsetDateTime.now(ZoneOffset.UTC));

        // 2.Act
        final boolean exists = dao.existsReview(reservationId, true);

        // 3.Assert
        Assertions.assertTrue(exists);
    }

    @Test
    void testExistsReviewReturnsFalseForTheSideThatDidNotReview() {
        // 1.Arrange
        final long carId = insertCar("REV122");
        final long reservationId = insertFinishedReservation(carId, riderId);
        insertRiderReview(reservationId, carId, 5, "Seeded", OffsetDateTime.now(ZoneOffset.UTC));

        // 2.Act
        final boolean exists = dao.existsReview(reservationId, false);

        // 3.Assert
        Assertions.assertFalse(exists);
    }

    @Test
    void testInsertReviewRejectsASecondReviewOfTheSameSide() {
        // 1. Arrange — another request stored the rider's review after this one checked there was none
        final long carId = insertCar("REV110");
        final long reservationId = insertFinishedReservation(carId, riderId);
        insertRiderReview(reservationId, carId, 4, "Rider side", OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act / 3. Assert
        Assertions.assertThrows(DataIntegrityViolationException.class,
                () -> dao.insertReview(reservationId, true, 5, "Again", null));
    }

    @Test
    void testInsertReviewStoresBothSidesOfAReservation() {
        // 1. Arrange
        final long carId = insertCar("REV111");
        final long reservationId = insertFinishedReservation(carId, riderId);
        insertRiderReview(reservationId, carId, 4, "Rider side", OffsetDateTime.now(ZoneOffset.UTC));

        // 2. Act
        dao.insertReview(reservationId, false, 5, "Owner side", null);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(List.of("Owner side", "Rider side"), jdbcTemplate.queryForList(
                "SELECT comment FROM reviews WHERE reservation_id = ? ORDER BY comment", String.class, reservationId));
    }

    @Test
    void testFindReviewsForReservationPaginatedIncludesRatedAndOmittedNewestFirst() {
        // 1.Arrange
        final long carId = insertCar("RSV001");
        final long reservationId = insertFinishedReservation(carId, riderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-02T10:00:00Z");
        insertRiderReview(reservationId, carId, 4, "rated", t);
        insertOwnerReview(reservationId, carId, null, null, t.plusHours(1));

        // 2.Act
        final Page<Review> page = dao.findReviewsForReservation(reservationId, 0, 10);

        // 3.Assert
        Assertions.assertEquals(
                List.of(reviewIdFor(reservationId, false), reviewIdFor(reservationId, true)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindReviewsForReservationPaginatedRespectsPageOffsetAndTotal() {
        // 1.Arrange
        final long carId = insertCar("RSV002");
        final long reservationId = insertFinishedReservation(carId, riderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-02T12:00:00Z");
        insertRiderReview(reservationId, carId, 5, "older", t);
        insertOwnerReview(reservationId, carId, null, null, t.plusHours(1));

        // 2.Act
        final Page<Review> page = dao.findReviewsForReservation(reservationId, 1, 1);

        // 3.Assert
        Assertions.assertEquals(2L, page.getTotalItems());
        Assertions.assertEquals(
                List.of(reviewIdFor(reservationId, true)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindReviewsForReservationPaginatedReturnsEmptyWhenReservationHasNoReviews() {
        // 1.Arrange
        final long carId = insertCar("RSV003");
        final long reservationId = insertFinishedReservation(carId, riderId);

        // 2.Act
        final Page<Review> page = dao.findReviewsForReservation(reservationId, 0, 10);

        // 3.Assert
        Assertions.assertTrue(page.getContent().isEmpty());
        Assertions.assertEquals(0L, page.getTotalItems());
    }

    @Test
    void testFindPublicReviewsForCarListsTheRatedRiderReviewsOfThatCarNewestFirst() {
        // 1.Arrange
        final long carId = insertCar("CAR001");
        final long otherCarId = insertCar("CAR002");
        final long newer = insertFinishedReservation(carId, riderId);
        final long older = insertFinishedReservation(carId, otherRiderId);
        final long unrated = insertFinishedReservation(carId, riderId);
        final long ofAnotherCar = insertFinishedReservation(otherCarId, riderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-03T10:00:00Z");
        insertRiderReview(newer, carId, 5, "newer", t.plusHours(1));
        insertRiderReview(older, carId, 4, "older", t);
        insertOwnerReview(older, carId, 3, "of the rider", t.plusHours(2));
        insertRiderReview(unrated, carId, null, null, t.plusHours(3));
        insertRiderReview(ofAnotherCar, otherCarId, 2, "of another car", t.plusHours(4));

        // 2.Act
        final Page<Review> page = dao.findPublicReviewsForCar(carId, 0, 10);

        // 3.Assert
        Assertions.assertEquals(
                List.of(reviewIdFor(newer, true), reviewIdFor(older, true)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindPublicReviewsForCarReturnsTheRowsOfTheSecondPage() {
        // 1.Arrange
        final long carId = insertCar("CAR003");
        final long newer = insertFinishedReservation(carId, riderId);
        final long older = insertFinishedReservation(carId, otherRiderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-03T10:00:00Z");
        insertRiderReview(newer, carId, 5, "newer", t.plusHours(1));
        insertRiderReview(older, carId, 4, "older", t);

        // 2.Act
        final Page<Review> page = dao.findPublicReviewsForCar(carId, 1, 1);

        // 3.Assert
        Assertions.assertEquals(
                List.of(reviewIdFor(older, true)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindPublicReviewsForCarCountsOnlyTheRatedRiderReviewsOfThatCar() {
        // 1.Arrange
        final long carId = insertCar("CAR004");
        final long otherCarId = insertCar("CAR005");
        final long reservationId = insertFinishedReservation(carId, riderId);
        final long unrated = insertFinishedReservation(carId, otherRiderId);
        final long ofAnotherCar = insertFinishedReservation(otherCarId, riderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-03T10:00:00Z");
        insertRiderReview(reservationId, carId, 5, "rated", t);
        insertOwnerReview(reservationId, carId, 3, "of the rider", t);
        insertRiderReview(unrated, carId, null, null, t);
        insertRiderReview(ofAnotherCar, otherCarId, 2, "of another car", t);

        // 2.Act
        final Page<Review> page = dao.findPublicReviewsForCar(carId, 0, 10);

        // 3.Assert
        Assertions.assertEquals(1L, page.getTotalItems());
    }

    @Test
    void testFindReviewsReceivedByUserListsTheOnesOfTheirCarsAndOfTheirTripsNewestFirst() {
        // 1.Arrange — the owner also rents the car of another user
        final long ownCarId = insertCar("RCV001");
        final long rentedCarId = insertCar("RCV002", otherRiderId);
        final long asOwner = insertFinishedReservation(ownCarId, riderId);
        final long asRider = insertFinishedReservation(rentedCarId, ownerId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-04T10:00:00Z");
        insertRiderReview(asOwner, ownCarId, 5, "about the owner", t.plusHours(1));
        insertOwnerReview(asRider, rentedCarId, 4, "about the owner as a rider", t);

        // 2.Act
        final Page<Review> page = dao.findReviewsReceivedByUser(ownerId, null, 0, 10);

        // 3.Assert
        Assertions.assertEquals(
                List.of(reviewIdFor(asOwner, true), reviewIdFor(asRider, false)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
    }

    @ParameterizedTest
    @CsvSource({"OWNER, true", "RIDER, false"})
    void testFindReviewsReceivedByUserInOneRoleListsAndCountsOnlyThose(
            final ReservationParticipantRole role, final boolean madeByRider) {
        // 1.Arrange — the owner also rents the car of another user
        final long ownCarId = insertCar("RCV006");
        final long rentedCarId = insertCar("RCV007", otherRiderId);
        final long asOwner = insertFinishedReservation(ownCarId, riderId);
        final long asRider = insertFinishedReservation(rentedCarId, ownerId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-04T10:00:00Z");
        insertRiderReview(asOwner, ownCarId, 5, "about the owner", t.plusHours(1));
        insertOwnerReview(asRider, rentedCarId, 4, "about the owner as a rider", t);

        // 2.Act
        final Page<Review> page = dao.findReviewsReceivedByUser(ownerId, role, 0, 10);

        // 3.Assert
        Assertions.assertEquals(
                List.of(reviewIdFor(madeByRider ? asOwner : asRider, madeByRider)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
        Assertions.assertEquals(1L, page.getTotalItems());
    }

    @Test
    void testFindReviewsReceivedByUserLeavesOutTheWrittenAndTheUnratedOnes() {
        // 1.Arrange
        final long carId = insertCar("RCV003");
        final long received = insertFinishedReservation(carId, riderId);
        final long unrated = insertFinishedReservation(carId, otherRiderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-04T10:00:00Z");
        insertRiderReview(received, carId, 5, "received", t);
        insertOwnerReview(received, carId, 3, "written", t.plusHours(1));
        insertRiderReview(unrated, carId, null, null, t.plusHours(2));

        // 2.Act
        final Page<Review> page = dao.findReviewsReceivedByUser(ownerId, null, 0, 10);

        // 3.Assert
        Assertions.assertEquals(
                List.of(reviewIdFor(received, true)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindReviewsReceivedByUserReturnsTheRowsOfTheSecondPage() {
        // 1.Arrange
        final long carId = insertCar("RCV004");
        final long newer = insertFinishedReservation(carId, riderId);
        final long older = insertFinishedReservation(carId, otherRiderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-04T10:00:00Z");
        insertRiderReview(newer, carId, 5, "newer", t.plusHours(1));
        insertRiderReview(older, carId, 4, "older", t);

        // 2.Act
        final Page<Review> page = dao.findReviewsReceivedByUser(ownerId, null, 1, 1);

        // 3.Assert
        Assertions.assertEquals(
                List.of(reviewIdFor(older, true)),
                page.getContent().stream().map(Review::getId).collect(Collectors.toList()));
    }

    @Test
    void testFindReviewsReceivedByUserCountsEveryRowOnAnyPage() {
        // 1.Arrange
        final long carId = insertCar("RCV005");
        final long first = insertFinishedReservation(carId, riderId);
        final long second = insertFinishedReservation(carId, otherRiderId);
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-04T10:00:00Z");
        insertRiderReview(first, carId, 5, "newer", t.plusHours(1));
        insertRiderReview(second, carId, 4, "older", t);

        // 2.Act
        final Page<Review> page = dao.findReviewsReceivedByUser(ownerId, null, 1, 1);

        // 3.Assert
        Assertions.assertEquals(2L, page.getTotalItems());
    }
    @Test
    void testFindAverageRatingForCounterpartyAveragesWhatRidersSaidOfAnOwner() {
        // 1.Arrange
        final long carId = insertCar("AVG01");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long firstId = insertFinishedReservation(carId, riderId);
        final long secondId = insertFinishedReservation(carId, riderId);
        insertRiderReview(firstId, carId, 5, null, now);
        insertRiderReview(secondId, carId, 4, null, now);
        insertOwnerReview(firstId, carId, 2, null, now);
        insertOwnerReview(secondId, carId, 1, null, now);

        // 2.Act / 3.Assert
        Assertions.assertEquals(
                0, new BigDecimal("4.5").compareTo(dao.findAverageRatingForCounterparty(ownerId, true).orElseThrow()));
    }

    @Test
    void testFindAverageRatingForCounterpartyAveragesWhatOwnersSaidOfARider() {
        // 1.Arrange
        final long carId = insertCar("AVG01");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long firstId = insertFinishedReservation(carId, riderId);
        final long secondId = insertFinishedReservation(carId, riderId);
        insertRiderReview(firstId, carId, 5, null, now);
        insertRiderReview(secondId, carId, 4, null, now);
        insertOwnerReview(firstId, carId, 2, null, now);
        insertOwnerReview(secondId, carId, 1, null, now);

        // 2.Act / 3.Assert
        Assertions.assertEquals(
                0, new BigDecimal("1.5").compareTo(dao.findAverageRatingForCounterparty(riderId, false).orElseThrow()));
    }

    @Test
    void testFindAverageRatingsAsOwnerForUserIdsLeavesOutUsersWithoutReviews() {
        // 1.Arrange
        final long carId = insertCar("AVG01");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long firstId = insertFinishedReservation(carId, riderId);
        final long secondId = insertFinishedReservation(carId, riderId);
        insertRiderReview(firstId, carId, 5, null, now);
        insertRiderReview(secondId, carId, 4, null, now);
        insertOwnerReview(firstId, carId, 2, null, now);
        insertOwnerReview(secondId, carId, 1, null, now);

        // 2.Act
        final Map<Long, BigDecimal> averages = dao.findAverageRatingsAsOwnerForUserIds(List.of(ownerId, riderId));

        // 3.Assert
        Assertions.assertEquals(Set.of(ownerId), averages.keySet());
    }

    @Test
    void testFindAverageRatingsAsRiderForUserIdsAveragesWhatOwnersSaid() {
        // 1.Arrange
        final long carId = insertCar("AVG01");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long firstId = insertFinishedReservation(carId, riderId);
        final long secondId = insertFinishedReservation(carId, riderId);
        insertRiderReview(firstId, carId, 5, null, now);
        insertRiderReview(secondId, carId, 4, null, now);
        insertOwnerReview(firstId, carId, 2, null, now);
        insertOwnerReview(secondId, carId, 1, null, now);

        // 2.Act
        final Map<Long, BigDecimal> averages =
                dao.findAverageRatingsAsRiderForUserIds(List.of(riderId, otherRiderId));

        // 3.Assert
        Assertions.assertEquals(0, new BigDecimal("1.5").compareTo(averages.get(riderId)));
    }
}
