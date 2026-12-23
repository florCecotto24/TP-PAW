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

    @Test
    void testGetReminderReservationsListsOnlyTheAcceptedPickupsOfTheWindowStillUnreminded() {
        // 1. Arrange
        final OffsetDateTime from = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final OffsetDateTime to = from.plusDays(1);
        final long dueId = insertDatedReservation("accepted", from.plusHours(2), from.plusDays(3), null, null);
        final long remindedId = insertDatedReservation("accepted", from.plusHours(3), from.plusDays(3), null, null);
        jdbcTemplate.update("UPDATE reservations SET pickup_reminder_email_sent = TRUE WHERE id = ?", remindedId);
        insertDatedReservation("pending", from.plusHours(2), from.plusDays(3), null, null);
        insertDatedReservation("accepted", to, to.plusDays(3), null, null);

        // 2. Act
        final List<Long> ids = ids(notificationDao.getReminderReservations(from, to));

        // 3. Assert
        Assertions.assertEquals(List.of(dueId), ids);
    }

    @Test
    void testFindPendingPaymentPastDeadlineListsOnlyThePendingOnesWhoseDeadlinePassed() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final OffsetDateTime pickup = now.plusDays(5);
        final long overdueId =
                insertDatedReservation("pending", pickup, pickup.plusDays(2), now.minusMinutes(1), null);
        insertDatedReservation("pending", pickup, pickup.plusDays(2), now.plusMinutes(1), null);
        insertDatedReservation("accepted", pickup, pickup.plusDays(2), now.minusMinutes(1), null);

        // 2. Act
        final List<Long> ids = ids(notificationDao.findPendingPaymentPastDeadline(now));

        // 3. Assert
        Assertions.assertEquals(List.of(overdueId), ids);
    }

    @Test
    void testFindReservationsForReturnReminderEmailListsOnlyTheReturnsWithinTheLead() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final OffsetDateTime pickup = now.minusDays(2);
        final long dueId = insertDatedReservation("started", pickup, now.plusHours(3), null, null);
        insertDatedReservation("started", pickup, now.plusHours(30), null, null);
        insertDatedReservation("started", pickup, now.minusHours(1), null, null);
        insertDatedReservation("cancelled_by_rider", pickup, now.plusHours(3), null, null);
        final long remindedId = insertDatedReservation("started", pickup, now.plusHours(3), null, null);
        jdbcTemplate.update("UPDATE reservations SET return_reminder_email_sent = TRUE WHERE id = ?", remindedId);

        // 2. Act
        final List<Long> ids = ids(notificationDao.findReservationsForReturnReminderEmail(now, 24));

        // 3. Assert
        Assertions.assertEquals(List.of(dueId), ids);
    }

    @Test
    void testFindReservationsForReturnCheckoutEmailListsOnlyTheEndedOnesStillNotReturned() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final OffsetDateTime pickup = now.minusDays(2);
        final long dueId = insertDatedReservation("started", pickup, now.minusHours(1), null, null);
        insertDatedReservation("started", pickup, now.plusHours(1), null, null);
        final long returnedId = insertDatedReservation("started", pickup, now.minusHours(1), null, null);
        jdbcTemplate.update("UPDATE reservations SET car_returned = TRUE WHERE id = ?", returnedId);
        final long askedId = insertDatedReservation("started", pickup, now.minusHours(1), null, null);
        jdbcTemplate.update("UPDATE reservations SET return_checkout_email_sent = TRUE WHERE id = ?", askedId);

        // 2. Act
        final List<Long> ids = ids(notificationDao.findReservationsForReturnCheckoutEmail(now));

        // 3. Assert
        Assertions.assertEquals(List.of(dueId), ids);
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
