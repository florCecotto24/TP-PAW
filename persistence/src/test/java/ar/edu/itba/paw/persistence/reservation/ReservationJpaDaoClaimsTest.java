package ar.edu.itba.paw.persistence.reservation;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** The claims of the reservation sweeps: each reads its condition again on the locked row before setting its flag. */
class ReservationJpaDaoClaimsTest extends ReservationDaoTestSupport {

    @Autowired
    private ReservationDao dao;

    @Test
    void testClaimPendingPaymentProofEmailSentDoesNotClaimTwice() {
        // 1. Arrange — another request (or scheduler run) already claimed the reminder
        final long reservationId = loadedPendingReservation();
        jdbcTemplate.update(
                "UPDATE reservations SET pending_paymentproof_email_sent = TRUE WHERE id = ?", reservationId);

        // 2. Act
        final int claimed = dao.claimPendingPaymentProofEmailSent(reservationId);

        // 3. Assert — no second email
        Assertions.assertEquals(0, claimed);
    }

    // --- Sweep claims: the condition that selected the row is read again on the locked row ---------

    private long loadedReservation(final String statusLower) {
        final long reservationId = insertReservation(statusLower, false, null, null);
        em.find(Reservation.class, reservationId);
        return reservationId;
    }

    private long loadedRefundDebt() {
        return loadedRefundDebt("cancelled_by_owner");
    }

    private long loadedRefundDebt(final String status) {
        final long reservationId = insertReservation(
                status, true, null, OffsetDateTime.parse("2026-04-10T12:00:00Z"));
        em.find(Reservation.class, reservationId);
        return reservationId;
    }

    @Test
    void testClaimPickupReminderEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("accepted");
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider' WHERE id = ?", reservationId);

        // 2. Act
        dao.claimPickupReminderEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT pickup_reminder_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimReturnReminderEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_owner' WHERE id = ?", reservationId);

        // 2. Act
        dao.claimReturnReminderEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT return_reminder_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimReturnCheckoutEmailSentSkipsACarReturnedAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");
        jdbcTemplate.update("UPDATE reservations SET car_returned = TRUE WHERE id = ?", reservationId);

        // 2. Act
        dao.claimReturnCheckoutEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT return_checkout_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimReturnCheckoutEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_owner' WHERE id = ?", reservationId);

        // 2. Act
        dao.claimReturnCheckoutEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT return_checkout_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimRiderReviewInviteEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_owner' WHERE id = ?", reservationId);

        // 2. Act
        dao.claimRiderReviewInviteEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT rider_review_invite_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimPendingPaymentProofEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider' WHERE id = ?", reservationId);

        // 2. Act
        dao.claimPendingPaymentProofEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT pending_paymentproof_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimPendingRefundEmailSentSkipsARefundNoLongerRequired() {
        // 1. Arrange
        final long reservationId = loadedRefundDebt();
        jdbcTemplate.update("UPDATE reservations SET payment_refund_required = FALSE WHERE id = ?", reservationId);

        // 2. Act
        dao.claimPendingRefundEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT pending_refund_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimRiderReviewInviteEmailSentSkipsAReservationReviewedAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("finished");
        insertReview(reservationId, true);

        // 2. Act
        dao.claimRiderReviewInviteEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT rider_review_invite_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimPendingPaymentProofEmailSentSkipsAReceiptAttachedAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        jdbcTemplate.update("UPDATE reservations SET payment_receipt_file_id = ? WHERE id = ?",
                insertStoredFile("paid.pdf"), reservationId);

        // 2. Act
        dao.claimPendingPaymentProofEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT pending_paymentproof_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimPendingRefundEmailSentSkipsAReceiptAttachedAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedRefundDebt();
        jdbcTemplate.update("UPDATE reservations SET payment_refund_receipt_file_id = ? WHERE id = ?",
                insertStoredFile("refunded.pdf"), reservationId);

        // 2. Act
        dao.claimPendingRefundEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT pending_refund_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimPickupReminderEmailSentSetsTheFlagOfAnEligibleReservation() {
        // 1. Arrange
        final long reservationId = loadedReservation("accepted");

        // 2. Act
        dao.claimPickupReminderEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT pickup_reminder_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimReturnReminderEmailSentSetsTheFlagOfAnEligibleReservation() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");

        // 2. Act
        dao.claimReturnReminderEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT return_reminder_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimReturnCheckoutEmailSentSetsTheFlagOfAnEligibleReservation() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");

        // 2. Act
        dao.claimReturnCheckoutEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT return_checkout_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimRiderReviewInviteEmailSentSetsTheFlagOfAnEligibleReservation() {
        // 1. Arrange
        final long reservationId = loadedReservation("finished");

        // 2. Act
        dao.claimRiderReviewInviteEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT rider_review_invite_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testClaimPendingPaymentProofEmailSentSetsTheFlagOfAnEligibleReservation() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();

        // 2. Act
        dao.claimPendingPaymentProofEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT pending_paymentproof_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled_by_rider", "cancelled_by_owner", "cancelled_by_admin"})
    void testClaimPendingRefundEmailSentSetsTheFlagOfAnEligibleReservation(final String status) {
        // 1. Arrange
        final long reservationId = loadedRefundDebt(status);

        // 2. Act
        dao.claimPendingRefundEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT pending_refund_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }
}
