package ar.edu.itba.paw.persistence.reservation;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** Owed refund receipts: which are overdue and which blocked owners no longer owe one. */
class ReservationRefundProofJpaDaoTest extends ReservationDaoTestSupport {

    @Autowired
    private ReservationRefundProofDao refundProofDao;

    @Test
    void testFindReservationsWithOverdueRefundProofReturnsOnlyPastDueWithoutReceipt() {
        // 1. Arrange — three reservations: overdue (no receipt), overdue (receipt uploaded), future deadline.
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        final long overdueWithoutReceiptId = insertReservation(
                "cancelled_by_owner", true, null,
                OffsetDateTime.parse("2026-05-30T00:00:00Z"));
        final long overdueWithReceiptId = insertReservation(
                "cancelled_by_owner", true, insertStoredFile("rcpt.pdf"),
                OffsetDateTime.parse("2026-05-30T00:00:00Z"));
        final long futureDeadlineId = insertReservation(
                "cancelled_by_owner", true, null,
                OffsetDateTime.parse("2026-06-10T00:00:00Z"));

        // 2. Act
        final List<Reservation> overdue = refundProofDao.findReservationsWithOverdueRefundProof(now);

        // 3. Assert — only the past-deadline, receipt-less, refund-required reservation comes back.
        final List<Long> ids = overdue.stream().map(Reservation::getId).toList();
        Assertions.assertTrue(ids.contains(overdueWithoutReceiptId));
        Assertions.assertFalse(ids.contains(overdueWithReceiptId));
        Assertions.assertFalse(ids.contains(futureDeadlineId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled_by_rider", "cancelled_by_owner", "cancelled_by_admin"})
    void testFindReservationsWithOverdueRefundProofFindsWhoeverCancelled(final String status) {
        // 1. Arrange
        final long reservationId = insertReservation(
                status, true, null, OffsetDateTime.parse("2026-05-30T00:00:00Z"));

        // 2. Act
        final List<Reservation> overdue =
                refundProofDao.findReservationsWithOverdueRefundProof(OffsetDateTime.parse("2026-06-01T12:00:00Z"));

        // 3. Assert
        Assertions.assertEquals(List.of(reservationId), overdue.stream().map(Reservation::getId).toList());
    }

    @Test
    void testFindReservationsWithOverdueRefundProofExcludesNonCancelledStatuses() {
        // 1. Arrange — a 'finished' reservation with overdue deadline must not surface.
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        insertReservation(
                "finished", true, null,
                OffsetDateTime.parse("2026-05-29T00:00:00Z"));

        // 2. Act
        final List<Reservation> overdue = refundProofDao.findReservationsWithOverdueRefundProof(now);

        // 3. Assert
        Assertions.assertTrue(overdue.isEmpty());
    }

    @Test
    void testCountOverdueRefundProofsForOwnerCountsOnlyTrueOverdueRows() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        insertReservation("cancelled_by_owner", true, null,
                OffsetDateTime.parse("2026-05-30T00:00:00Z"));
        insertReservation("cancelled_by_rider", true, null,
                OffsetDateTime.parse("2026-05-31T00:00:00Z"));
        insertReservation("cancelled_by_admin", true, null,
                OffsetDateTime.parse("2026-05-31T00:00:00Z"));
        insertReservation("cancelled_by_owner", true, insertStoredFile("ok.pdf"),
                OffsetDateTime.parse("2026-05-30T00:00:00Z"));
        insertReservation("cancelled_by_owner", true, null,
                OffsetDateTime.parse("2026-06-10T00:00:00Z"));

        // 2. Act
        final long count = refundProofDao.countOverdueRefundProofsForOwner(ownerId, now);

        // 3. Assert — three past-deadline + receipt-less + refund-required rows.
        Assertions.assertEquals(3L, count);
    }

    @ParameterizedTest
    @CsvSource({"REFUND_OVERDUE, true", "ADMIN, false"})
    void testFindRefundOverdueBlockedOwnerIdsWithoutOverdueProofListsOnlyARefundBlock(
            final String reason, final boolean listed) {
        // 1.Arrange — the overdue receipt was stored
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        insertReservation("cancelled_by_owner", true, insertStoredFile("paid.pdf"),
                OffsetDateTime.parse("2026-05-30T00:00:00Z"));
        blockOwner(reason);

        // 2.Act
        final List<Long> owners = refundProofDao.findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(now);

        // 3.Assert
        Assertions.assertEquals(listed, owners.contains(ownerId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"cancelled_by_rider", "cancelled_by_owner", "cancelled_by_admin"})
    void testFindRefundOverdueBlockedOwnerIdsWithoutOverdueProofSkipsAnOwnerWhoStillOwesOne(final String status) {
        // 1.Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        insertReservation(status, true, null,
                OffsetDateTime.parse("2026-05-30T00:00:00Z"));
        blockOwner("REFUND_OVERDUE");

        // 2.Act
        final List<Long> owners = refundProofDao.findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(now);

        // 3.Assert
        Assertions.assertTrue(owners.isEmpty());
    }

    @Test
    void testFindRefundOverdueBlockedOwnerIdsWithoutOverdueProofIgnoresAReceiptNotYetDue() {
        // 1.Arrange — the receipt is owed, but its deadline has not passed
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        insertReservation("cancelled_by_owner", true, null,
                OffsetDateTime.parse("2026-06-10T00:00:00Z"));
        blockOwner("REFUND_OVERDUE");

        // 2.Act
        final List<Long> owners = refundProofDao.findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(now);

        // 3.Assert
        Assertions.assertEquals(List.of(ownerId), owners);
    }

    @Test
    void testCountOverdueRefundProofsForOwnerReturnsZeroForUnrelatedOwner() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        insertReservation("cancelled_by_owner", true, null,
                OffsetDateTime.parse("2026-05-30T00:00:00Z"));

        // 2. Act
        final long count = refundProofDao.countOverdueRefundProofsForOwner(ownerId + 9999L, now);

        // 3. Assert
        Assertions.assertEquals(0L, count);
    }

    @Test
    void testFindOverdueRefundProofReservationIdsByOwnerIdsListsThemOldestDeadlineFirst() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        final long newerId = insertReservation(
                "cancelled_by_owner", true, null, OffsetDateTime.parse("2026-05-30T00:00:00Z"));
        final long olderId = insertReservation(
                "cancelled_by_rider", true, null, OffsetDateTime.parse("2026-05-20T00:00:00Z"));
        insertReservation("cancelled_by_owner", true, insertStoredFile("paid.pdf"),
                OffsetDateTime.parse("2026-05-20T00:00:00Z"));
        insertReservation("cancelled_by_owner", true, null, OffsetDateTime.parse("2026-06-10T00:00:00Z"));

        // 2. Act
        final Map<Long, List<Long>> byOwner =
                refundProofDao.findOverdueRefundProofReservationIdsByOwnerIds(List.of(ownerId, riderId), now);

        // 3. Assert
        Assertions.assertEquals(Map.of(ownerId, List.of(olderId, newerId)), byOwner);
    }

    private void blockOwner(final String reason) {
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = ? WHERE id = ?", reason, ownerId);
    }
}
