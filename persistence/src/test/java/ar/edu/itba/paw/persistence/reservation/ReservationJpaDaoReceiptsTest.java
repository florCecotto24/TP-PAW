package ar.edu.itba.paw.persistence.reservation;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.dto.reservation.PaymentConfirmation;
import ar.edu.itba.paw.models.dto.reservation.ReceiptAttachment;

/** The payment and refund receipts of a reservation: storing them and confirming the payment with them. */
class ReservationJpaDaoReceiptsTest extends ReservationDaoTestSupport {

    @Autowired
    private ReservationDao dao;

    @Test
    void testAttachPaymentReceiptStoresTheFile() {
        // 1. Arrange
        final long receiptId = insertStoredFile("payment.pdf");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2099-06-15T10:00:00Z"),
                OffsetDateTime.parse("2099-06-20T18:00:00Z"),
                now.plusHours(24),
                null);
        em.flush();
        em.clear();

        // 2. Act
        dao.attachPaymentReceipt(reservationId, riderId, receiptId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                receiptId,
                jdbcTemplate.queryForObject(
                        "SELECT payment_receipt_file_id FROM reservations WHERE id = ?",
                        Long.class,
                        reservationId));
    }

    @Test
    void testAttachPaymentReceiptKeepsTheReservationPending() {
        // 1. Arrange
        final long receiptId = insertStoredFile("payment.pdf");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2099-06-15T10:00:00Z"),
                OffsetDateTime.parse("2099-06-20T18:00:00Z"),
                now.plusHours(24),
                null);
        em.flush();
        em.clear();

        // 2. Act
        dao.attachPaymentReceipt(reservationId, riderId, receiptId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                "pending",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testAttachPaymentReceiptReplacesAnEarlierReceipt() {
        // 1. Arrange
        final long existingReceiptId = insertStoredFile("existing.pdf");
        final long newReceiptId = insertStoredFile("replacement.pdf");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2099-06-15T10:00:00Z"),
                OffsetDateTime.parse("2099-06-20T18:00:00Z"),
                now.plusHours(24),
                existingReceiptId);
        em.flush();
        em.clear();

        // 2. Act
        dao.attachPaymentReceipt(reservationId, riderId, newReceiptId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                newReceiptId,
                jdbcTemplate.queryForObject(
                        "SELECT payment_receipt_file_id FROM reservations WHERE id = ?",
                        Long.class,
                        reservationId));
    }

    @Test
    void testAttachPaymentReceiptReturnsTheReplacedReceipt() {
        // 1. Arrange
        final long existingReceiptId = insertStoredFile("existing.pdf");
        final long newReceiptId = insertStoredFile("replacement.pdf");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2099-06-15T10:00:00Z"),
                OffsetDateTime.parse("2099-06-20T18:00:00Z"),
                now.plusHours(24),
                existingReceiptId);
        em.flush();
        em.clear();

        // 2. Act
        final ReceiptAttachment attachment = dao.attachPaymentReceipt(reservationId, riderId, newReceiptId, now);

        // 3. Assert
        Assertions.assertEquals(Optional.of(existingReceiptId), attachment.getReplacedFileId());
    }

    @Test
    void testAttachPaymentReceiptRejectsAPastDeadline() {
        // 1. Arrange
        final long receiptId = insertStoredFile("late.pdf");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2099-06-15T10:00:00Z"),
                OffsetDateTime.parse("2099-06-20T18:00:00Z"),
                now.minusHours(1),
                null);
        em.flush();
        em.clear();

        // 2. Act
        dao.attachPaymentReceipt(reservationId, riderId, receiptId, now);
        em.flush();

        // 3. Assert
        Assertions.assertNull(jdbcTemplate.queryForObject(
                "SELECT payment_receipt_file_id FROM reservations WHERE id = ?", Long.class, reservationId));
    }

    @Test
    void testAcceptWithPaymentReceiptAcceptsAPendingReservationWithReceipt() {
        // 1. Arrange
        final long receiptId = insertStoredFile("payment.pdf");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2099-06-15T10:00:00Z"),
                OffsetDateTime.parse("2099-06-20T18:00:00Z"),
                now.plusHours(24),
                receiptId);
        em.flush();
        em.clear();

        // 2. Act
        dao.acceptWithPaymentReceipt(reservationId, riderId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                "accepted",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testAcceptWithPaymentReceiptLeavesAReservationWithoutReceiptPending() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2099-06-15T10:00:00Z"),
                OffsetDateTime.parse("2099-06-20T18:00:00Z"),
                now.plusHours(24),
                null);
        em.flush();
        em.clear();

        // 2. Act
        dao.acceptWithPaymentReceipt(reservationId, riderId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals("pending", statusOf(reservationId));
    }

    @Test
    void testAcceptWithPaymentReceiptRejectsAPastDeadline() {
        // 1. Arrange
        final long receiptId = insertStoredFile("payment.pdf");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2099-06-15T10:00:00Z"),
                OffsetDateTime.parse("2099-06-20T18:00:00Z"),
                now.minusHours(1),
                receiptId);
        em.flush();
        em.clear();

        // 2. Act
        final PaymentConfirmation outcome = dao.acceptWithPaymentReceipt(reservationId, riderId, now);

        // 3. Assert
        Assertions.assertEquals(PaymentConfirmation.DEADLINE_PASSED, outcome);
    }

    @Test
    void testAcceptWithPaymentReceiptLeavesTheReservationPendingPastTheDeadline() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = overduePendingReservation(insertStoredFile("payment.pdf"), now);

        // 2. Act
        dao.acceptWithPaymentReceipt(reservationId, riderId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals("pending", statusOf(reservationId));
    }

    @Test
    void testAcceptPendingWithPaymentReceiptPastDeadlineAcceptsAnUnconfirmedReceipt() {
        // 1.Arrange
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = overduePendingReservation(insertStoredFile("unconfirmed.pdf"), now);

        // 2.Act
        dao.acceptPendingWithPaymentReceiptPastDeadline(reservationId, now);
        em.flush();

        // 3.Assert
        Assertions.assertEquals("accepted", statusOf(reservationId));
    }

    @Test
    void testAcceptPendingWithPaymentReceiptPastDeadlineLeavesAReservationWithoutReceipt() {
        // 1.Arrange
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = overduePendingReservation(null, now);

        // 2.Act
        dao.acceptPendingWithPaymentReceiptPastDeadline(reservationId, now);
        em.flush();

        // 3.Assert
        Assertions.assertEquals("pending", statusOf(reservationId));
    }

    @Test
    void testAcceptPendingWithPaymentReceiptPastDeadlineWaitsForTheDeadline() {
        // 1.Arrange — the rider can still confirm it
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation("pending", now.plusDays(10), now.plusDays(12),
                now.plusHours(1), insertStoredFile("in-time.pdf"));
        em.flush();
        em.clear();

        // 2.Act
        dao.acceptPendingWithPaymentReceiptPastDeadline(reservationId, now);
        em.flush();

        // 3.Assert
        Assertions.assertEquals("pending", statusOf(reservationId));
    }

    @Test
    void testAcceptPendingWithPaymentReceiptPastDeadlineRejectsAReservationCancelledAfterLoading() {
        // 1.Arrange — overdue PENDING loaded here; the rider cancelled it in another request
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending", now.plusDays(10), now.plusDays(12), now.minusHours(1), insertStoredFile("late.pdf"));
        em.find(Reservation.class, reservationId);
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider' WHERE id = ?", reservationId);

        // 2.Act
        dao.acceptPendingWithPaymentReceiptPastDeadline(reservationId, now);
        em.flush();

        // 3.Assert
        Assertions.assertEquals("cancelled_by_rider", statusOf(reservationId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled_by_rider", "cancelled_by_owner", "cancelled_by_admin"})
    void testAttachRefundReceiptLinksStoredFileWhenCancelledWithRefundRequired(final String status) {
        // 1. Arrange
        final long refundReceiptId = insertStoredFile("refund.pdf");
        final long reservationId = insertReservation(
                status, true, null,
                OffsetDateTime.parse("2026-06-01T12:00:00Z"));
        em.flush();
        em.clear();

        // 2. Act
        dao.attachRefundReceipt(reservationId, ownerId, refundReceiptId, OffsetDateTime.now(ZoneOffset.UTC));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                refundReceiptId,
                jdbcTemplate.queryForObject(
                        "SELECT payment_refund_receipt_file_id FROM reservations WHERE id = ?",
                        Long.class,
                        reservationId));
    }

    @Test
    void testAttachRefundReceiptReplacesAnEarlierReceipt() {
        // 1. Arrange
        final long existingReceiptId = insertStoredFile("refund.pdf");
        final long newReceiptId = insertStoredFile("refund-again.pdf");
        final long reservationId = insertReservation(
                "cancelled_by_owner", true, null,
                OffsetDateTime.parse("2026-06-01T12:00:00Z"));
        jdbcTemplate.update(
                "UPDATE reservations SET payment_refund_receipt_file_id = ? WHERE id = ?",
                existingReceiptId, reservationId);
        em.flush();
        em.clear();

        // 2. Act
        dao.attachRefundReceipt(reservationId, ownerId, newReceiptId, OffsetDateTime.now(ZoneOffset.UTC));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                newReceiptId,
                jdbcTemplate.queryForObject(
                        "SELECT payment_refund_receipt_file_id FROM reservations WHERE id = ?",
                        Long.class,
                        reservationId));
    }

    @Test
    void testAttachPaymentReceiptRejectsAReservationCancelledAfterItWasLoaded() {
        // 1. Arrange — the rider cancelled in another request after this one loaded the reservation
        final long reservationId = loadedPendingReservation();
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider' WHERE id = ?", reservationId);
        final long receiptId = insertStoredFile("late-receipt.pdf");

        // 2. Act
        dao.attachPaymentReceipt(reservationId, riderId, receiptId, OffsetDateTime.now(ZoneOffset.UTC));
        em.flush();

        // 3. Assert
        Assertions.assertNull(jdbcTemplate.queryForObject(
                "SELECT payment_receipt_file_id FROM reservations WHERE id = ?", Long.class, reservationId));
    }

    @Test
    void testAcceptWithPaymentReceiptRejectsAReservationCancelledAfterItWasLoaded() {
        // 1. Arrange — the receipt is stored, and the rider cancelled in another request after this one loaded it
        final long reservationId = loadedPendingReservation();
        final long receiptId = insertStoredFile("receipt.pdf");
        jdbcTemplate.update(
                "UPDATE reservations SET status = 'cancelled_by_rider', payment_receipt_file_id = ? WHERE id = ?",
                receiptId, reservationId);

        // 2. Act
        final PaymentConfirmation outcome =
                dao.acceptWithPaymentReceipt(reservationId, riderId, OffsetDateTime.now(ZoneOffset.UTC));

        // 3. Assert
        Assertions.assertEquals(PaymentConfirmation.NOT_PENDING, outcome);
    }

    @Test
    void testAcceptWithPaymentReceiptKeepsTheCancellationMadeAfterTheReservationWasLoaded() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        final long receiptId = insertStoredFile("receipt.pdf");
        jdbcTemplate.update(
                "UPDATE reservations SET status = 'cancelled_by_rider', payment_receipt_file_id = ? WHERE id = ?",
                receiptId, reservationId);

        // 2. Act
        dao.acceptWithPaymentReceipt(reservationId, riderId, OffsetDateTime.now(ZoneOffset.UTC));
        em.flush();

        // 3. Assert
        Assertions.assertEquals("cancelled_by_rider", statusOf(reservationId));
    }
}
