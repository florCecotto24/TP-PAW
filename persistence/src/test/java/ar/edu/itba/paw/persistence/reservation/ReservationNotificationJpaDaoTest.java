package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

/** Reservations due for a scheduled email or review step. */
class ReservationNotificationJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private ReservationNotificationDao notificationDao;

    @PersistenceContext
    private EntityManager em;

    private long ownerId;
    private long riderId;
    private long carId;

    @BeforeEach
    void seedCatalog() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "owner-r@test.com", "Owner", "Test");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "rider-r@test.com", "Rider", "Test");
        ownerId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "owner-r@test.com");
        riderId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "rider-r@test.com");

        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", "BrandX", true);
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = ?", Long.class, "BrandX");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, ?)",
                brandId, "ModelX", true, "HATCHBACK");
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = ?", Long.class, "ModelX");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, status, "
                        + "model_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                ownerId, "RES001", "MANUAL", "GASOLINE", "active", modelId, now, now);
        carId = jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = ?", Long.class, "RES001");
    }

    @Test
    void testFindReservationsWithDuePendingPaymentProofSkipsAPassedDeadline() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2026-06-15T10:00:00Z"),
                OffsetDateTime.parse("2026-06-20T18:00:00Z"),
                now.minusMinutes(5),
                null);
        em.flush();
        em.clear();

        // 2. Act
        final List<Reservation> due = notificationDao.findReservationsWithDuePendingPaymentProof(now);

        // 3. Assert
        Assertions.assertTrue(due.isEmpty());
    }

    @Test
    void testFindReservationsWithDuePendingRefundProofSkipsAPassedDeadline() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        insertReservation("cancelled_by_owner", true, null, now.minusMinutes(5));
        em.flush();
        em.clear();

        // 2. Act
        final List<Reservation> due = notificationDao.findReservationsWithDuePendingRefundProof(now);

        // 3. Assert
        Assertions.assertTrue(due.isEmpty());
    }

    @Test
    void testFindReservationsWithDuePendingRefundProofFindsADeadlineWithinTheLead() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = insertReservation("cancelled_by_owner", true, null, now.plusMinutes(30));
        em.flush();
        em.clear();

        // 2. Act
        final List<Reservation> due = notificationDao.findReservationsWithDuePendingRefundProof(now);

        // 3. Assert
        Assertions.assertEquals(List.of(reservationId), due.stream().map(Reservation::getId).toList());
    }

    @Test
    void testFindReservationsWithDuePendingPaymentProofExcludesCancelledRows() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long pendingId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2026-06-15T10:00:00Z"),
                OffsetDateTime.parse("2026-06-20T18:00:00Z"),
                now.plusHours(1),
                null);
        insertReservation("cancelled_by_rider", false, null, null);
        em.flush();
        em.clear();

        // 2. Act
        final List<Reservation> due = notificationDao.findReservationsWithDuePendingPaymentProof(now);

        // 3. Assert
        final List<Long> ids = due.stream().map(Reservation::getId).toList();
        Assertions.assertTrue(ids.contains(pendingId));
        Assertions.assertEquals(1, ids.size());
    }

    @Test
    void testFindReservationsForRiderReviewInviteEmailListsAReservationWithoutThatReview() {
        // 1. Arrange — an ended reservation the rider has not reviewed
        final long reservationId = insertReservation("finished", false, null, null);

        // 2. Act
        final List<Long> ids = ids(notificationDao.findReservationsForRiderReviewInviteEmail(OffsetDateTime.parse("2026-06-01T12:00:00Z")));

        // 3. Assert
        Assertions.assertTrue(ids.contains(reservationId));
    }

    @Test
    void testFindReservationsForRiderReviewInviteEmailSkipsAReservationAlreadyReviewed() {
        // 1. Arrange
        final long reservationId = insertReservation("finished", false, null, null);
        insertReview(reservationId, true);

        // 2. Act
        final List<Long> ids = ids(notificationDao.findReservationsForRiderReviewInviteEmail(OffsetDateTime.parse("2026-06-01T12:00:00Z")));

        // 3. Assert
        Assertions.assertFalse(ids.contains(reservationId));
    }

    @Test
    void testFindReservationsForRiderReviewAutoSkipListsAReservationWithoutThatReview() {
        // 1. Arrange — an ended reservation the rider has not reviewed
        final long reservationId = insertReservation("finished", false, null, null);

        // 2. Act
        final List<Long> ids = ids(notificationDao.findReservationsForRiderReviewAutoSkip(OffsetDateTime.parse("2026-06-05T00:00:00Z")));

        // 3. Assert
        Assertions.assertTrue(ids.contains(reservationId));
    }

    @Test
    void testFindReservationsForRiderReviewAutoSkipSkipsAReservationAlreadyReviewed() {
        // 1. Arrange
        final long reservationId = insertReservation("finished", false, null, null);
        insertReview(reservationId, true);

        // 2. Act
        final List<Long> ids = ids(notificationDao.findReservationsForRiderReviewAutoSkip(OffsetDateTime.parse("2026-06-05T00:00:00Z")));

        // 3. Assert
        Assertions.assertFalse(ids.contains(reservationId));
    }

    @Test
    void testFindReservationsForOwnerReviewAutoSkipListsAReservationWithoutThatReview() {
        // 1. Arrange — a returned reservation the owner has not reviewed
        final long reservationId = insertReturnedReservation("finished", OffsetDateTime.parse("2026-06-08T00:00:00Z"));

        // 2. Act
        final List<Long> ids = ids(notificationDao.findReservationsForOwnerReviewAutoSkip(OffsetDateTime.parse("2026-06-15T00:00:00Z")));

        // 3. Assert
        Assertions.assertTrue(ids.contains(reservationId));
    }

    @Test
    void testFindReservationsForOwnerReviewAutoSkipSkipsAReservationAlreadyReviewed() {
        // 1. Arrange
        final long reservationId = insertReturnedReservation("finished", OffsetDateTime.parse("2026-06-08T00:00:00Z"));
        insertReview(reservationId, false);

        // 2. Act
        final List<Long> ids = ids(notificationDao.findReservationsForOwnerReviewAutoSkip(OffsetDateTime.parse("2026-06-15T00:00:00Z")));

        // 3. Assert
        Assertions.assertFalse(ids.contains(reservationId));
    }

    private static List<Long> ids(final List<Reservation> reservations) {
        return reservations.stream().map(Reservation::getId).toList();
    }

    /**
     * Seeds a reservation row via JDBC so arrange never exercises {@link ReservationDao#createReservationForCar}.
     */
    private long insertDatedReservation(
            final String statusLower,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final OffsetDateTime paymentProofDeadlineAt,
            final Long paymentReceiptFileId) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, "
                        + "total_price, created_at, updated_at, payment_proof_deadline_at, "
                        + "payment_receipt_file_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                riderId,
                carId,
                toTimestamp(startDate),
                toTimestamp(endDate),
                statusLower,
                new BigDecimal("100.00"),
                toTimestamp(now),
                toTimestamp(now),
                paymentProofDeadlineAt == null ? null : toTimestamp(paymentProofDeadlineAt),
                paymentReceiptFileId);
        return jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM reservations WHERE car_id = ?", Long.class, carId);
    }

    private static java.sql.Timestamp toTimestamp(final OffsetDateTime value) {
        return java.sql.Timestamp.from(value.toInstant());
    }

    private void insertReview(final long reservationId, final boolean madeByRider) {
        jdbcTemplate.update(
                "INSERT INTO reviews (reservation_id, made_by_rider, car_id, created_at, rating) "
                        + "VALUES (?, ?, ?, ?, ?)",
                reservationId, madeByRider, carId, OffsetDateTime.now(ZoneOffset.UTC), 5);
    }

    private long insertReturnedReservation(final String statusLower, final OffsetDateTime carReturnedAt) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, "
                        + "total_price, created_at, updated_at, car_returned, car_returned_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                riderId, carId,
                LocalDate.of(2026, 4, 1).atStartOfDay(),
                LocalDate.of(2026, 4, 3).atStartOfDay(),
                statusLower, new BigDecimal("100.00"),
                now, now,
                true,
                carReturnedAt);
        return jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM reservations WHERE car_id = ?", Long.class, carId);
    }

    private long insertReservation(
            final String statusLower,
            final boolean refundRequired,
            final Long receiptFileId,
            final OffsetDateTime refundDeadline) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, "
                        + "total_price, created_at, updated_at, payment_refund_required, "
                        + "payment_refund_receipt_file_id, refund_proof_deadline_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                riderId, carId,
                LocalDate.of(2026, 4, 1).atStartOfDay(),
                LocalDate.of(2026, 4, 3).atStartOfDay(),
                statusLower, new BigDecimal("100.00"),
                now, now,
                refundRequired,
                receiptFileId,
                refundDeadline);
        return jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM reservations WHERE car_id = ?", Long.class, carId);
    }
}
