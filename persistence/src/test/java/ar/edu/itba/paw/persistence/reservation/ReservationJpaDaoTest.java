package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.PersistenceUnitUtil;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.dto.reservation.PaymentConfirmation;
import ar.edu.itba.paw.models.dto.reservation.ReceiptAttachment;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.persistence.support.DaoIntegrationTestSupport;

/** Phase 1 coverage: refund-overdue queries that drive the owner-blocking sweep. */
class ReservationJpaDaoTest extends DaoIntegrationTestSupport {

    @Autowired
    private ReservationDao dao;

    @Autowired
    private ReservationNotificationDao notificationDao;

    @Autowired
    private ReservationRefundProofDao refundProofDao;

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
        insertReservation("cancelled_by_owner", true, insertStoredFile("ok.pdf"),
                OffsetDateTime.parse("2026-05-30T00:00:00Z"));
        insertReservation("cancelled_by_owner", true, null,
                OffsetDateTime.parse("2026-06-10T00:00:00Z"));

        // 2. Act
        final long count = refundProofDao.countOverdueRefundProofsForOwner(ownerId, now);

        // 3. Assert — two past-deadline + receipt-less + refund-required rows.
        Assertions.assertEquals(2L, count);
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

    @Test
    void testFindRefundOverdueBlockedOwnerIdsWithoutOverdueProofSkipsAnOwnerWhoStillOwesOne() {
        // 1.Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        insertReservation("cancelled_by_owner", true, null,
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

    private void blockOwner(final String reason) {
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = ? WHERE id = ?", reason, ownerId);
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
    void testExistsByRiderIdAndCarIdReturnsTrueWhenRiderHasReservation() {
        // 1. Arrange
        insertReservation("accepted", false, null, null);

        // 2. Act
        final boolean exists = dao.existsByRiderIdAndCarId(riderId, carId);

        // 3. Assert
        Assertions.assertTrue(exists);
    }

    @Test
    void testExistsByRiderIdAndCarIdReturnsFalseForUnrelatedRider() {
        // 1. Arrange
        insertReservation("accepted", false, null, null);

        // 2. Act
        final boolean exists = dao.existsByRiderIdAndCarId(riderId + 9999L, carId);

        // 3. Assert
        Assertions.assertFalse(exists);
    }

    @Test
    void testExistsBetweenUsersFindsTheOwnerForTheRider() {
        // 1. Arrange
        insertReservation("accepted", false, null, null);

        // 2. Act
        final boolean exists = dao.existsBetweenUsers(riderId, ownerId);

        // 3. Assert
        Assertions.assertTrue(exists);
    }

    @Test
    void testExistsBetweenUsersFindsTheRiderForTheOwner() {
        // 1. Arrange
        insertReservation("accepted", false, null, null);

        // 2. Act
        final boolean exists = dao.existsBetweenUsers(ownerId, riderId);

        // 3. Assert
        Assertions.assertTrue(exists);
    }

    @Test
    void testExistsBetweenUsersIgnoresACancelledReservation() {
        // 1. Arrange
        insertReservation("cancelled_by_owner", false, null, null);

        // 2. Act
        final boolean exists = dao.existsBetweenUsers(riderId, ownerId);

        // 3. Assert
        Assertions.assertFalse(exists);
    }

    @Test
    void testExistsBetweenUsersCountsAPendingReservation() {
        // 1. Arrange
        insertReservation("pending", false, null, null);

        // 2. Act
        final boolean exists = dao.existsBetweenUsers(riderId, ownerId);

        // 3. Assert
        Assertions.assertTrue(exists);
    }

    @Test
    void testExistsBetweenUsersReturnsFalseWithoutReservations() {
        // 1. Arrange — the users and the car of seedCatalog, with no reservation

        // 2. Act
        final boolean exists = dao.existsBetweenUsers(riderId, ownerId);

        // 3. Assert
        Assertions.assertFalse(exists);
    }

    @Test
    void testExistsBetweenUsersReturnsFalseForTwoRidersOfTheSameOwner() {
        // 1. Arrange — each rider has a reservation, but with the owner and not with each other
        final long firstRiderId = riderId;
        insertReservation("accepted", false, null, null);
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "other-r@test.com", "Other", "Test");
        riderId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, "other-r@test.com");
        insertReservation("finished", false, null, null);

        // 2. Act
        final boolean exists = dao.existsBetweenUsers(firstRiderId, riderId);

        // 3. Assert
        Assertions.assertFalse(exists);
    }

    @Test
    void testFindAcceptedReservationIdsWithStartOnOrBeforeReturnsOnlyDueAccepted() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long dueAcceptedId = createAcceptedReservation(
                OffsetDateTime.parse("2026-06-10T10:00:00Z"),
                OffsetDateTime.parse("2026-06-15T18:00:00Z"));
        final long futureAcceptedId = createAcceptedReservation(
                OffsetDateTime.parse("2026-06-11T10:00:00Z"),
                OffsetDateTime.parse("2026-06-15T18:00:00Z"));
        createAcceptedReservation(
                OffsetDateTime.parse("2026-06-09T10:00:00Z"),
                OffsetDateTime.parse("2026-06-12T18:00:00Z"),
                Reservation.Status.STARTED);
        em.flush();
        em.clear();

        // 2. Act
        final List<Long> ids = dao.findAcceptedReservationIdsWithStartOnOrBefore(now);

        // 3. Assert
        Assertions.assertEquals(List.of(dueAcceptedId), ids);
        Assertions.assertFalse(ids.contains(futureAcceptedId));
    }

    @Test
    void testTransitionAcceptedToStartedIfDueUpdatesWhenPickupReached() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = createAcceptedReservation(
                OffsetDateTime.parse("2026-06-10T10:00:00Z"),
                OffsetDateTime.parse("2026-06-15T18:00:00Z"));
        em.flush();
        em.clear();

        // 2. Act
        final int updated = dao.transitionAcceptedToStartedIfDue(reservationId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(1, updated);
        Assertions.assertEquals(
                "started",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testTransitionAcceptedToStartedIfDueNoOpWhenPickupStillFuture() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = createAcceptedReservation(
                OffsetDateTime.parse("2026-06-11T10:00:00Z"),
                OffsetDateTime.parse("2026-06-15T18:00:00Z"));
        em.flush();
        em.clear();

        // 2. Act
        final int updated = dao.transitionAcceptedToStartedIfDue(reservationId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0, updated);
        Assertions.assertEquals(
                "accepted",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testApplyAdminCarPauseCancellationSkipsAStartedReservation() {
        // 1. Arrange — the car is already with the rider
        final long reservationId = startedPaidReservation();

        // 2. Act
        final int updated = dao.applyAdminCarPauseCancellation(
                reservationId, OffsetDateTime.parse("2026-06-10T12:00:00Z"));

        // 3. Assert
        Assertions.assertEquals(0, updated);
    }

    @Test
    void testApplyAdminCarPauseCancellationKeepsAStartedReservationGoing() {
        // 1. Arrange
        final long reservationId = startedPaidReservation();

        // 2. Act
        dao.applyAdminCarPauseCancellation(reservationId, OffsetDateTime.parse("2026-06-10T12:00:00Z"));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                "started",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testFindReservationsCancelledByAdminPauseListsThePendingAndAcceptedOnes() {
        // 1. Arrange
        final OffsetDateTime start = OffsetDateTime.parse("2026-06-15T10:00:00Z");
        final long pending = createAcceptedReservation(start, start.plusDays(2), Reservation.Status.PENDING);
        final long accepted = createAcceptedReservation(start.plusDays(3), start.plusDays(4));
        createAcceptedReservation(start.minusDays(5), start.plusDays(5), Reservation.Status.STARTED);
        createAcceptedReservation(start.minusDays(9), start.minusDays(7), Reservation.Status.FINISHED);
        em.flush();
        em.clear();

        // 2. Act
        final List<Reservation> found = dao.findReservationsCancelledByAdminPause(carId);

        // 3. Assert
        Assertions.assertEquals(List.of(pending, accepted), found.stream().map(Reservation::getId).toList());
    }

    @Test
    void testFindReservationsCancelledByAdminPauseFetchesWhatTheMailsRead() {
        // 1. Arrange
        final OffsetDateTime start = OffsetDateTime.parse("2026-06-15T10:00:00Z");
        createAcceptedReservation(start, start.plusDays(2));
        em.flush();
        em.clear();

        // 2. Act
        final Reservation found = dao.findReservationsCancelledByAdminPause(carId).get(0);

        // 3. Assert — the mails read the rider, the car and its owner without a query per row
        final PersistenceUnitUtil loaded = em.getEntityManagerFactory().getPersistenceUnitUtil();
        Assertions.assertTrue(loaded.isLoaded(found.getRider())
                && loaded.isLoaded(found.getCar())
                && loaded.isLoaded(found.getCar().getOwner()));
    }

    @Test
    void testFindStartedReservationIdsWithEndOnOrBeforeListsTheOverdueTrips() {
        // 1. Arrange — cutoff 2026-06-10T12:00Z
        final OffsetDateTime cutoff = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long overdue = createAcceptedReservation(
                cutoff.minusDays(6), cutoff.minusDays(1), Reservation.Status.STARTED);
        createAcceptedReservation(cutoff.minusDays(2), cutoff.plusHours(1), Reservation.Status.STARTED);
        createAcceptedReservation(cutoff.minusDays(9), cutoff.minusDays(8), Reservation.Status.FINISHED);
        em.flush();

        // 2. Act
        final List<Long> ids = dao.findStartedReservationIdsWithEndOnOrBefore(cutoff);

        // 3. Assert
        Assertions.assertEquals(List.of(overdue), ids);
    }

    @Test
    void testFinishStartedIfOverdueFinishesTheTrip() {
        // 1. Arrange
        final OffsetDateTime cutoff = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = createAcceptedReservation(
                cutoff.minusDays(6), cutoff.minusDays(1), Reservation.Status.STARTED);
        em.flush();
        em.clear();

        // 2. Act
        dao.finishStartedIfOverdue(reservationId, cutoff, cutoff.plusDays(3));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                "finished",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testFinishStartedIfOverdueLeavesTheReturnUnmarked() {
        // 1. Arrange — only the owner says the car came back
        final OffsetDateTime cutoff = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = createAcceptedReservation(
                cutoff.minusDays(6), cutoff.minusDays(1), Reservation.Status.STARTED);
        em.flush();
        em.clear();

        // 2. Act
        dao.finishStartedIfOverdue(reservationId, cutoff, cutoff.plusDays(3));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                Boolean.FALSE,
                jdbcTemplate.queryForObject(
                        "SELECT car_returned FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testFinishStartedIfOverdueWaitsForTheGracePeriod() {
        // 1. Arrange — the planned return is after the cutoff
        final OffsetDateTime cutoff = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = createAcceptedReservation(
                cutoff.minusDays(2), cutoff.plusHours(1), Reservation.Status.STARTED);
        em.flush();
        em.clear();

        // 2. Act
        final int updated = dao.finishStartedIfOverdue(reservationId, cutoff, cutoff.plusDays(3));

        // 3. Assert
        Assertions.assertEquals(0, updated);
    }

    private long startedPaidReservation() {
        final long reservationId = createAcceptedReservation(
                OffsetDateTime.parse("2026-06-08T10:00:00Z"),
                OffsetDateTime.parse("2026-06-20T18:00:00Z"),
                Reservation.Status.STARTED);
        jdbcTemplate.update(
                "UPDATE reservations SET payment_receipt_file_id = ? WHERE id = ?",
                insertStoredFile("paid.pdf"), reservationId);
        em.flush();
        em.clear();
        return reservationId;
    }

    @Test
    void testApplyAdminCarPauseCancellationMarksAcceptedAsCancelledByOwner() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long receiptId = insertStoredFile("paid.pdf");
        final long reservationId = createAcceptedReservation(
                OffsetDateTime.parse("2026-06-15T10:00:00Z"),
                OffsetDateTime.parse("2026-06-20T18:00:00Z"));
        jdbcTemplate.update(
                "UPDATE reservations SET payment_receipt_file_id = ? WHERE id = ?",
                receiptId, reservationId);
        em.flush();
        em.clear();

        // 2. Act
        final int updated = dao.applyAdminCarPauseCancellation(reservationId, now.plusHours(12));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(1, updated);
        Assertions.assertEquals(
                "cancelled_by_owner",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
        Assertions.assertEquals(
                Boolean.TRUE,
                jdbcTemplate.queryForObject(
                        "SELECT payment_refund_required FROM reservations WHERE id = ?",
                        Boolean.class,
                        reservationId));
    }

    @Test
    void testUpdateParticipantCancellationWithRefundMetaNoOpWhenPendingHasReceipt() {
        // 1. Arrange
        final long receiptId = insertStoredFile("race.pdf");
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2026-06-15T10:00:00Z"),
                OffsetDateTime.parse("2026-06-20T18:00:00Z"),
                OffsetDateTime.parse("2026-06-14T10:00:00Z"),
                receiptId);
        em.flush();
        em.clear();

        // 2. Act
        final int updated = dao.updateParticipantCancellationWithRefundMeta(
                reservationId, Reservation.Status.CANCELLED_BY_RIDER, OffsetDateTime.parse("2026-06-15T10:00:00Z"));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0, updated);
        Assertions.assertEquals(
                "pending",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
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
    void testCancelPendingMissingPaymentProofIfEligibleCancelsUnpaidPendingPastDeadline() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = insertDatedReservation(
                "pending",
                OffsetDateTime.parse("2026-06-15T10:00:00Z"),
                OffsetDateTime.parse("2026-06-20T18:00:00Z"),
                now.minusHours(1),
                null);
        em.flush();
        em.clear();

        // 2. Act
        final int updated = dao.cancelPendingMissingPaymentProofIfEligible(reservationId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(1, updated);
        Assertions.assertEquals(
                "cancelled_due_to_missing_payment_proof",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testCancelPendingMissingPaymentProofIfEligibleNoOpWhenAlreadyAccepted() {
        // 1. Arrange — simulates sweep racing after receipt upload moved row to accepted.
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        final long reservationId = createAcceptedReservation(
                OffsetDateTime.parse("2026-06-15T10:00:00Z"),
                OffsetDateTime.parse("2026-06-20T18:00:00Z"));
        em.flush();
        em.clear();

        // 2. Act
        final int updated = dao.cancelPendingMissingPaymentProofIfEligible(reservationId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0, updated);
        Assertions.assertEquals(
                "accepted",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testHasActiveOverlapByCarReturnsTrueWhenBlockingReservationExists() {
        // 1. Arrange
        final OffsetDateTime start = OffsetDateTime.parse("2026-06-15T10:00:00Z");
        final OffsetDateTime end = OffsetDateTime.parse("2026-06-20T18:00:00Z");
        insertDatedReservation(
                "pending", start, end, OffsetDateTime.parse("2026-06-14T10:00:00Z"), null);
        em.flush();
        em.clear();

        // 2. Act
        final boolean overlaps = dao.hasActiveOverlapByCar(carId, start, end);

        // 3. Assert
        Assertions.assertTrue(overlaps);
    }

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
        final PaymentConfirmation outcome = dao.acceptWithPaymentReceipt(reservationId, riderId, now);

        // 3. Assert
        Assertions.assertEquals(PaymentConfirmation.RECEIPT_MISSING, outcome);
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
    void testCancelPendingMissingPaymentProofIfEligibleKeepsAPendingWithAReceipt() {
        // 1.Arrange — the receipt was stored in time but the rider never confirmed the payment
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = overduePendingReservation(insertStoredFile("unconfirmed.pdf"), now);

        // 2.Act
        dao.cancelPendingMissingPaymentProofIfEligible(reservationId, now);
        em.flush();

        // 3.Assert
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
        final int accepted = dao.acceptPendingWithPaymentReceiptPastDeadline(reservationId, now);

        // 3.Assert
        Assertions.assertEquals(0, accepted);
    }

    private long overduePendingReservation(final Long receiptId, final OffsetDateTime now) {
        final long reservationId = insertDatedReservation(
                "pending", now.plusDays(10), now.plusDays(12), now.minusHours(1), receiptId);
        em.flush();
        em.clear();
        return reservationId;
    }

    private String statusOf(final long reservationId) {
        return jdbcTemplate.queryForObject("SELECT status FROM reservations WHERE id = ?", String.class, reservationId);
    }

    @Test
    void testAttachRefundReceiptLinksStoredFileWhenCancelledWithRefundRequired() {
        // 1. Arrange
        final long refundReceiptId = insertStoredFile("refund.pdf");
        final long reservationId = insertReservation(
                "cancelled_by_owner", true, null,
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

    private long createAcceptedReservation(
            final OffsetDateTime startDate,
            final OffsetDateTime endDate) {
        return createAcceptedReservation(startDate, endDate, Reservation.Status.ACCEPTED);
    }

    private long createAcceptedReservation(
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final Reservation.Status status) {
        return insertDatedReservation(status.dbValue(), startDate, endDate, null, null);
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

    // --- Lock-and-refresh: the locked write must decide on the current row, not on the copy the
    // persistence context already holds. Each test loads the reservation first, then changes the row with
    // JDBC (as another committed transaction would) and calls the locked DAO method.

    /** A PENDING, receipt-less reservation already loaded into the persistence context. */
    private long loadedPendingReservation() {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending", now.plusDays(10), now.plusDays(12), now.plusDays(1), null);
        em.find(Reservation.class, reservationId);
        return reservationId;
    }

    @Test
    void testAttachPaymentReceiptRejectsAReservationCancelledAfterItWasLoaded() {
        // 1. Arrange — the rider cancelled in another request after this one loaded the reservation
        final long reservationId = loadedPendingReservation();
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider' WHERE id = ?", reservationId);
        final long receiptId = insertStoredFile("late-receipt.pdf");

        // 2. Act
        final ReceiptAttachment attachment =
                dao.attachPaymentReceipt(reservationId, riderId, receiptId, OffsetDateTime.now(ZoneOffset.UTC));

        // 3. Assert
        Assertions.assertFalse(attachment.isAttached());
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
    void testUpdateRiderPendingReservationPeriodRejectsAReceiptAttachedAfterLoading() {
        // 1. Arrange — the payment proof arrived in another request after this one loaded the reservation
        final long reservationId = loadedPendingReservation();
        final long receiptId = insertStoredFile("paid-meanwhile.pdf");
        jdbcTemplate.update("UPDATE reservations SET payment_receipt_file_id = ? WHERE id = ?", receiptId, reservationId);
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        // 2. Act
        final int updated = dao.updateRiderPendingReservationPeriod(
                reservationId, riderId, now.plusDays(20), now.plusDays(22), new BigDecimal("300.00"));

        // 3. Assert
        Assertions.assertEquals(0, updated);
    }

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

    @Test
    void testCancelPendingMissingPaymentProofIfEligibleRejectsAPaymentConfirmedAfterLoading() {
        // 1. Arrange — overdue PENDING loaded here; the rider confirmed the payment in another request
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending", now.plusDays(10), now.plusDays(12), now.minusHours(1), null);
        em.find(Reservation.class, reservationId);
        jdbcTemplate.update("UPDATE reservations SET status = 'accepted' WHERE id = ?", reservationId);

        // 2. Act
        final int cancelled = dao.cancelPendingMissingPaymentProofIfEligible(reservationId, now);

        // 3. Assert
        Assertions.assertEquals(0, cancelled);
    }

    // --- Editing a pending reservation must not extend its unpaid hold.

    @Test
    void testUpdateRiderPendingReservationPeriodKeepsThePaymentProofDeadline() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        final OffsetDateTime deadline = jdbcTemplate.queryForObject(
                "SELECT payment_proof_deadline_at FROM reservations WHERE id = ?", OffsetDateTime.class, reservationId);
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        // 2. Act
        dao.updateRiderPendingReservationPeriod(
                reservationId, riderId, now.plusDays(20), now.plusDays(22), new BigDecimal("300.00"));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(deadline.toInstant(), jdbcTemplate.queryForObject(
                "SELECT payment_proof_deadline_at FROM reservations WHERE id = ?", OffsetDateTime.class, reservationId)
                .toInstant());
    }

    @Test
    void testUpdateRiderPendingReservationPeriodRejectsAnExpiredHold() {
        // 1. Arrange — still PENDING and unpaid, but the payment deadline passed (the scheduler will cancel it)
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final long reservationId = insertDatedReservation(
                "pending", now.plusDays(10), now.plusDays(12), now.minusMinutes(5), null);

        // 2. Act
        final int updated = dao.updateRiderPendingReservationPeriod(
                reservationId, riderId, now.plusDays(20), now.plusDays(22), new BigDecimal("300.00"));

        // 3. Assert
        Assertions.assertEquals(0, updated);
    }

    @Test
    void testALockedWriteReReadsTheVersionAndDoesNotConflict() {
        // 1. Arrange — loaded as PENDING; another request then changed the row (and its version)
        final long reservationId = loadedPendingReservation();
        final long receiptId = insertStoredFile("paid-meanwhile.pdf");
        jdbcTemplate.update(
                "UPDATE reservations SET status = 'accepted', payment_receipt_file_id = ?, version = version + 1 "
                        + "WHERE id = ?",
                receiptId, reservationId);

        // 2. Act — the locked method refreshes the row, so its write carries the current version
        dao.updateParticipantCancellationWithRefundMeta(
                reservationId, Reservation.Status.CANCELLED_BY_OWNER, OffsetDateTime.now(ZoneOffset.UTC).plusHours(24));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(2L, jdbcTemplate.queryForObject(
                "SELECT version FROM reservations WHERE id = ?", Long.class, reservationId));
    }

    // --- Cancellation refunds decided on the locked row, so a concurrent change cannot lose a refund.

    @Test
    void testParticipantCancellationRequiresARefundWhenThePaymentArrivedAfterLoading() {
        // 1. Arrange — loaded as PENDING without receipt; the rider's payment was accepted in another request
        final long reservationId = loadedPendingReservation();
        final long receiptId = insertStoredFile("paid-before-cancel.pdf");
        jdbcTemplate.update(
                "UPDATE reservations SET status = 'accepted', payment_receipt_file_id = ? WHERE id = ?",
                receiptId, reservationId);
        final OffsetDateTime deadline = OffsetDateTime.now(ZoneOffset.UTC).plusHours(24);

        // 2. Act
        dao.updateParticipantCancellationWithRefundMeta(reservationId, Reservation.Status.CANCELLED_BY_OWNER, deadline);
        em.flush();

        // 3. Assert — the rider paid, so the owner owes a refund
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT payment_refund_required FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testParticipantCancellationStoresTheRefundDeadlineWhenThePaymentArrivedAfterLoading() {
        // 1. Arrange — same race as above
        final long reservationId = loadedPendingReservation();
        final long receiptId = insertStoredFile("paid-before-cancel-2.pdf");
        jdbcTemplate.update(
                "UPDATE reservations SET status = 'accepted', payment_receipt_file_id = ? WHERE id = ?",
                receiptId, reservationId);
        final OffsetDateTime deadline = OffsetDateTime.now(ZoneOffset.UTC).plusHours(24);

        // 2. Act
        dao.updateParticipantCancellationWithRefundMeta(reservationId, Reservation.Status.CANCELLED_BY_OWNER, deadline);
        em.flush();

        // 3. Assert — without a deadline the overdue-refund sweep would never pick it up
        Assertions.assertNotNull(jdbcTemplate.queryForObject(
                "SELECT refund_proof_deadline_at FROM reservations WHERE id = ?", OffsetDateTime.class, reservationId));
    }

    @Test
    void testParticipantCancellationOfAnUnpaidReservationNeedsNoRefund() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        final OffsetDateTime deadline = OffsetDateTime.now(ZoneOffset.UTC).plusHours(24);

        // 2. Act
        dao.updateParticipantCancellationWithRefundMeta(reservationId, Reservation.Status.CANCELLED_BY_RIDER, deadline);
        em.flush();

        // 3. Assert — nothing was paid: no refund and no deadline
        Assertions.assertNull(jdbcTemplate.queryForObject(
                "SELECT refund_proof_deadline_at FROM reservations WHERE id = ?", OffsetDateTime.class, reservationId));
    }

    @Test
    void testAdminPauseCancellationRequiresARefundWhenThePaymentArrivedAfterLoading() {
        // 1. Arrange — loaded as PENDING without receipt; accepted with payment in another request
        final long reservationId = loadedPendingReservation();
        final long receiptId = insertStoredFile("paid-before-pause.pdf");
        jdbcTemplate.update(
                "UPDATE reservations SET status = 'accepted', payment_receipt_file_id = ? WHERE id = ?",
                receiptId, reservationId);

        // 2. Act
        dao.applyAdminCarPauseCancellation(reservationId, OffsetDateTime.now(ZoneOffset.UTC).plusHours(24));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT payment_refund_required FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    private static java.sql.Timestamp toTimestamp(final OffsetDateTime value) {
        return java.sql.Timestamp.from(value.toInstant());
    }

    // --- Review scheduler queries (regression for the `rv.madeByRider` JPQL path) -----------------
    // These three queries navigate `rv.madeByRider` inside a NOT EXISTS subquery. A prior version
    // referenced `rv.id.madeByRider` (a leftover from an old @EmbeddedId), which Hibernate cannot
    // dereference against the surrogate-id Review entity: building the query threw at runtime, so
    // every scheduler run failed. Executing each method here validates the JPQL path end to end.

    @Test
    void testFindReservationsForRiderReviewInviteEmailExecutesAndRespectsExistingReview() {
        // 1. Arrange — an ended reservation with no rider review yet.
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        final long pendingId = insertReservation("finished", false, null, null);

        // 2. Act
        final List<Reservation> pending = notificationDao.findReservationsForRiderReviewInviteEmail(now);

        // 3. Assert — surfaces while no rider review exists, disappears once one does.
        Assertions.assertTrue(pending.stream().map(Reservation::getId).toList().contains(pendingId));
        insertReview(pendingId, true);
        Assertions.assertFalse(notificationDao.findReservationsForRiderReviewInviteEmail(now)
                .stream().map(Reservation::getId).toList().contains(pendingId));
    }

    @Test
    void testFindReservationCardByIdCarriesTheRiderAndTheOwner() {
        // 1. Arrange
        final long reservationId = insertReservation("pending", false, null, null);

        // 2. Act
        final ReservationCard card = dao.findReservationCardById(reservationId).orElseThrow();

        // 3. Assert
        Assertions.assertEquals(List.of(riderId, ownerId), List.of(card.getRiderId(), card.getOwnerId()));
    }

    @Test
    void testFindReservationsForRiderReviewAutoSkipExecutesAndRespectsExistingReview() {
        // 1. Arrange
        final OffsetDateTime cutoff = OffsetDateTime.parse("2026-06-05T00:00:00Z");
        final long candidateId = insertReservation("finished", false, null, null);

        // 2. Act + 3. Assert
        Assertions.assertTrue(notificationDao.findReservationsForRiderReviewAutoSkip(cutoff)
                .stream().map(Reservation::getId).toList().contains(candidateId));
        insertReview(candidateId, true);
        Assertions.assertFalse(notificationDao.findReservationsForRiderReviewAutoSkip(cutoff)
                .stream().map(Reservation::getId).toList().contains(candidateId));
    }

    @Test
    void testFindReservationsForOwnerReviewAutoSkipExecutesAndRespectsExistingReview() {
        // 1. Arrange — a returned reservation with no owner review yet.
        final OffsetDateTime cutoff = OffsetDateTime.parse("2026-06-15T00:00:00Z");
        final long candidateId = insertReturnedReservation(
                "finished", OffsetDateTime.parse("2026-06-08T00:00:00Z"));

        // 2. Act + 3. Assert
        Assertions.assertTrue(notificationDao.findReservationsForOwnerReviewAutoSkip(cutoff)
                .stream().map(Reservation::getId).toList().contains(candidateId));
        insertReview(candidateId, false);
        Assertions.assertFalse(notificationDao.findReservationsForOwnerReviewAutoSkip(cutoff)
                .stream().map(Reservation::getId).toList().contains(candidateId));
    }

    @Test
    void testHasActiveReservationsOrPendingRefundsIsTrueForTheRiderOfARunningReservation() {
        // 1. Arrange
        insertReservation("accepted", false, null, null);

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds(riderId);

        // 3. Assert
        Assertions.assertTrue(blocked);
    }

    @Test
    void testHasActiveReservationsOrPendingRefundsIsTrueForTheOwnerOfARunningReservation() {
        // 1. Arrange
        insertReservation("pending", false, null, null);

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds(ownerId);

        // 3. Assert
        Assertions.assertTrue(blocked);
    }

    @Test
    void testHasActiveReservationsOrPendingRefundsIsTrueForTheRiderWhileARefundReceiptIsMissing() {
        // 1. Arrange — cancelled, refund required, no receipt yet: the rider still waits for the money.
        insertReservation("cancelled_by_owner", true, null, OffsetDateTime.parse("2026-06-10T00:00:00Z"));

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds(riderId);

        // 3. Assert
        Assertions.assertTrue(blocked);
    }

    @Test
    void testHasActiveReservationsOrPendingRefundsIsTrueForTheOwnerWhileARefundReceiptIsMissing() {
        // 1. Arrange — cancelled, refund required, no receipt yet: the owner still owes the money.
        insertReservation("cancelled_by_owner", true, null, OffsetDateTime.parse("2026-06-10T00:00:00Z"));

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds(ownerId);

        // 3. Assert
        Assertions.assertTrue(blocked);
    }

    @Test
    void testHasActiveReservationsOrPendingRefundsIsFalseForTheRiderOfAFinishedReservation() {
        // 1. Arrange
        insertReservation("finished", false, null, null);

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds(riderId);

        // 3. Assert
        Assertions.assertFalse(blocked);
    }

    @Test
    void testHasActiveReservationsOrPendingRefundsIsFalseForTheOwnerOfAFinishedReservation() {
        // 1. Arrange
        insertReservation("finished", false, null, null);

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds(ownerId);

        // 3. Assert
        Assertions.assertFalse(blocked);
    }

    @Test
    void testHasActiveReservationsOrPendingRefundsIsFalseForTheRiderOnceTheRefundReceiptIsUploaded() {
        // 1. Arrange
        insertReservation("cancelled_by_rider", true, insertStoredFile("refund.pdf"),
                OffsetDateTime.parse("2026-06-10T00:00:00Z"));

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds(riderId);

        // 3. Assert
        Assertions.assertFalse(blocked);
    }

    @Test
    void testHasActiveReservationsOrPendingRefundsIsFalseForTheOwnerOnceTheRefundReceiptIsUploaded() {
        // 1. Arrange
        insertReservation("cancelled_by_rider", true, insertStoredFile("refund.pdf"),
                OffsetDateTime.parse("2026-06-10T00:00:00Z"));

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds(ownerId);

        // 3. Assert
        Assertions.assertFalse(blocked);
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

    private long insertStoredFile(final String name) {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                ownerId, name, "application/pdf", new byte[] { 1, 2, 3 }, 3L, OffsetDateTime.now(ZoneOffset.UTC));
        return jdbcTemplate.queryForObject(
                "SELECT id FROM stored_files WHERE file_name = ?", Long.class, name);
    }

    // --- Sweep claims: the condition that selected the row is read again on the locked row ---------

    private long loadedReservation(final String statusLower) {
        final long reservationId = insertReservation(statusLower, false, null, null);
        em.find(Reservation.class, reservationId);
        return reservationId;
    }

    private long loadedRefundDebt() {
        final long reservationId = insertReservation(
                "cancelled_by_owner", true, null, OffsetDateTime.parse("2026-04-10T12:00:00Z"));
        em.find(Reservation.class, reservationId);
        return reservationId;
    }

    @Test
    void testClaimPickupReminderEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("accepted");
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider' WHERE id = ?", reservationId);

        // 2. Act
        final int claimed = dao.claimPickupReminderEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimReturnReminderEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_owner' WHERE id = ?", reservationId);

        // 2. Act
        final int claimed = dao.claimReturnReminderEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimReturnCheckoutEmailSentSkipsACarReturnedAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");
        jdbcTemplate.update("UPDATE reservations SET car_returned = TRUE WHERE id = ?", reservationId);

        // 2. Act
        final int claimed = dao.claimReturnCheckoutEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimReturnCheckoutEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_owner' WHERE id = ?", reservationId);

        // 2. Act
        final int claimed = dao.claimReturnCheckoutEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimRiderReviewInviteEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("started");
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_owner' WHERE id = ?", reservationId);

        // 2. Act
        final int claimed = dao.claimRiderReviewInviteEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimPendingPaymentProofEmailSentSkipsAReservationCancelledAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider' WHERE id = ?", reservationId);

        // 2. Act
        final int claimed = dao.claimPendingPaymentProofEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimPendingRefundEmailSentSkipsARefundNoLongerRequired() {
        // 1. Arrange
        final long reservationId = loadedRefundDebt();
        jdbcTemplate.update("UPDATE reservations SET payment_refund_required = FALSE WHERE id = ?", reservationId);

        // 2. Act
        final int claimed = dao.claimPendingRefundEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimRiderReviewInviteEmailSentSkipsAReservationReviewedAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedReservation("finished");
        insertReview(reservationId, true);

        // 2. Act
        final int claimed = dao.claimRiderReviewInviteEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimPendingPaymentProofEmailSentSkipsAReceiptAttachedAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        jdbcTemplate.update("UPDATE reservations SET payment_receipt_file_id = ? WHERE id = ?",
                insertStoredFile("paid.pdf"), reservationId);

        // 2. Act
        final int claimed = dao.claimPendingPaymentProofEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
    }

    @Test
    void testClaimPendingRefundEmailSentSkipsAReceiptAttachedAfterLoading() {
        // 1. Arrange
        final long reservationId = loadedRefundDebt();
        jdbcTemplate.update("UPDATE reservations SET payment_refund_receipt_file_id = ? WHERE id = ?",
                insertStoredFile("refunded.pdf"), reservationId);

        // 2. Act
        final int claimed = dao.claimPendingRefundEmailSent(reservationId);

        // 3. Assert
        Assertions.assertEquals(0, claimed);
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

    @Test
    void testClaimPendingRefundEmailSentSetsTheFlagOfAnEligibleReservation() {
        // 1. Arrange
        final long reservationId = loadedRefundDebt();

        // 2. Act
        dao.claimPendingRefundEmailSent(reservationId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT pending_refund_email_sent FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testLockReservationRereadsAStatusChangedAfterLoading() {
        // 1. Arrange
        final long reservationId = insertReservation("started", false, null, null);
        final Reservation loaded = em.find(Reservation.class, reservationId);
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_owner' WHERE id = ?", reservationId);

        // 2. Act
        dao.lockReservation(reservationId);

        // 3. Assert
        Assertions.assertEquals(Reservation.Status.CANCELLED_BY_OWNER, loaded.getStatus());
    }
}
