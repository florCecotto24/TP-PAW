package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** Reservations due for a scheduled email or review step. */
class ReservationNotificationJpaDaoTest extends ReservationDaoTestSupport {

    @Autowired
    private ReservationNotificationDao notificationDao;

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

    @ParameterizedTest
    @ValueSource(strings = {"cancelled_by_rider", "cancelled_by_owner", "cancelled_by_admin"})
    void testFindReservationsWithDuePendingRefundProofFindsADeadlineWithinTheLead(final String status) {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = insertReservation(status, true, null, now.plusMinutes(30));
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
}
