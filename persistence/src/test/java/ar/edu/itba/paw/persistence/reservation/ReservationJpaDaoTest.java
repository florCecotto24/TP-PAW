package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import javax.persistence.PersistenceUnitUtil;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;
import ar.edu.itba.paw.models.util.search.SortOrder;
import ar.edu.itba.paw.persistence.config.TestClock;

/** Reservation rows: locked writes, lists and overlaps. */
class ReservationJpaDaoTest extends ReservationDaoTestSupport {

    private static final OffsetDateTime TAKEN_FROM = OffsetDateTime.parse("2026-06-15T10:00:00Z");
    private static final OffsetDateTime TAKEN_UNTIL = OffsetDateTime.parse("2026-06-20T18:00:00Z");

    @Autowired
    private ReservationDao dao;

    @Autowired
    private TestClock clock;

    @AfterEach
    void restoreClock() {
        clock.useSystemTime();
    }

    @Test
    void testFindReservationReusingLoadedRunsNoQueryForALoadedReservation() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        final Statistics statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        final long before = statistics.getPrepareStatementCount();

        // 2. Act
        final Optional<Reservation> found = dao.findReservationReusingLoaded(reservationId);

        // 3. Assert
        final long statements = statistics.getPrepareStatementCount() - before;
        statistics.setStatisticsEnabled(false);
        Assertions.assertTrue(found.isPresent());
        Assertions.assertEquals(0, statements);
    }

    @Test
    void testFindReservationReusingLoadedFetchesTheRiderTheOwnerAndTheCatalog() {
        // 1. Arrange
        final long reservationId = insertReservation("accepted", false, null, null);
        final PersistenceUnitUtil loaded = em.getEntityManagerFactory().getPersistenceUnitUtil();

        // 2. Act
        final Reservation found = dao.findReservationReusingLoaded(reservationId).orElseThrow();

        // 3. Assert
        Assertions.assertTrue(loaded.isLoaded(found.getRider()));
        Assertions.assertTrue(loaded.isLoaded(found.getCar().getOwner()));
        Assertions.assertTrue(loaded.isLoaded(found.getCar().getCarModel().orElseThrow().getBrand()));
    }

    @Test
    void testFindReservationReusingLoadedFindsTheReservationOfACarWithoutAModel() {
        // 1. Arrange
        final long reservationId = insertReservation("accepted", false, null, null);
        jdbcTemplate.update("UPDATE cars SET model_id = NULL WHERE id = ?", carId);

        // 2. Act
        final Optional<Reservation> found = dao.findReservationReusingLoaded(reservationId);

        // 3. Assert
        Assertions.assertTrue(found.isPresent());
    }

    @Test
    void testFindReservationReusingLoadedIsEmptyForAMissingReservation() {
        // 1. Arrange — no reservation has that id

        // 2. Act
        final Optional<Reservation> found = dao.findReservationReusingLoaded(987654L);

        // 3. Assert
        Assertions.assertTrue(found.isEmpty());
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
    void testExistsBetweenUsersCountsACancelledReservationWithAPaymentToRefund() {
        // 1. Arrange
        insertReservation("cancelled_by_owner", true, null, null);

        // 2. Act
        final boolean exists = dao.existsBetweenUsers(ownerId, riderId);

        // 3. Assert
        Assertions.assertTrue(exists);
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
        dao.applyAdminCarPauseCancellation(reservationId, OffsetDateTime.parse("2026-06-10T12:00:00Z"));
        em.flush();

        // 3. Assert
        Assertions.assertEquals("started", statusOf(reservationId));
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
        dao.finishStartedIfOverdue(reservationId, cutoff, cutoff.plusDays(3));
        em.flush();

        // 3. Assert
        Assertions.assertEquals("started", statusOf(reservationId));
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
    void testApplyAdminCarPauseCancellationSkipsAnAcceptedReservationPastItsPickup() {
        // 1. Arrange — the sweep that marks it as started has not run yet
        clock.fixAt(Instant.parse("2026-06-15T10:05:00Z"));
        final long reservationId = createAcceptedReservation(
                OffsetDateTime.parse("2026-06-15T10:00:00Z"),
                OffsetDateTime.parse("2026-06-20T18:00:00Z"));
        em.flush();
        em.clear();

        // 2. Act
        dao.applyAdminCarPauseCancellation(reservationId, OffsetDateTime.parse("2026-06-15T22:05:00Z"));
        em.flush();

        // 3. Assert
        Assertions.assertEquals("accepted", statusOf(reservationId));
    }

    @Test
    void testApplyAdminCarPauseCancellationMarksAcceptedAsCancelledByAdmin() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-10T12:00:00Z");
        clock.fixAt(now.toInstant());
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
                "cancelled_by_admin",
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
    void testApplyAdminCarPauseCancellationMarksAnUnpaidPendingAsCancelledByAdmin() {
        // 1. Arrange
        final long reservationId = insertReservation("pending", false, null, null);

        // 2. Act
        dao.applyAdminCarPauseCancellation(reservationId, OffsetDateTime.parse("2026-06-10T12:00:00Z"));
        em.flush();

        // 3. Assert — nothing was paid: no refund
        Assertions.assertEquals(
                List.of("cancelled_by_admin", Boolean.FALSE),
                jdbcTemplate.queryForObject(
                        "SELECT status, payment_refund_required FROM reservations WHERE id = ?",
                        (rs, i) -> List.of(rs.getString(1), rs.getBoolean(2)), reservationId));
    }

    @Test
    void testApplyAdminCarPauseCancellationMovesTheUpdateTimeOfAPaidPending() {
        // 1. Arrange
        final OffsetDateTime before = OffsetDateTime.parse("2026-01-10T12:00:00Z");
        final long reservationId = insertReservation("pending", false, null, null);
        jdbcTemplate.update(
                "UPDATE reservations SET payment_receipt_file_id = ?, updated_at = ? WHERE id = ?",
                insertStoredFile("paid.pdf"), before, reservationId);

        // 2. Act
        dao.applyAdminCarPauseCancellation(reservationId, OffsetDateTime.parse("2026-06-10T12:00:00Z"));
        em.flush();

        // 3. Assert
        Assertions.assertTrue(jdbcTemplate.queryForObject(
                "SELECT updated_at FROM reservations WHERE id = ?", OffsetDateTime.class, reservationId)
                .isAfter(before));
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

    /** The car is taken from 2026-06-15T10:00Z to 2026-06-20T18:00Z. */
    @ParameterizedTest
    @CsvSource({
        "2026-06-15T10:00:00Z, 2026-06-20T18:00:00Z, true",
        "2026-06-16T10:00:00Z, 2026-06-17T10:00:00Z, true",
        "2026-06-14T10:00:00Z, 2026-06-21T10:00:00Z, true",
        "2026-06-12T10:00:00Z, 2026-06-15T10:01:00Z, true",
        "2026-06-12T10:00:00Z, 2026-06-15T10:00:00Z, false",
        "2026-06-20T17:59:00Z, 2026-06-22T10:00:00Z, true",
        "2026-06-20T18:00:00Z, 2026-06-22T10:00:00Z, false"
    })
    void testHasActiveOverlapByCarLeavesTheEdgesFree(
            final OffsetDateTime start, final OffsetDateTime end, final boolean expected) {
        // 1. Arrange
        insertDatedReservation("accepted", TAKEN_FROM, TAKEN_UNTIL, null, null);

        // 2. Act
        final boolean overlaps = dao.hasActiveOverlapByCar(carId, start, end);

        // 3. Assert
        Assertions.assertEquals(expected, overlaps);
    }

    @ParameterizedTest
    @CsvSource({
        "pending, true", "accepted, true", "started, true",
        "finished, false", "cancelled_by_rider, false", "cancelled_by_owner, false",
        "cancelled_by_admin, false"
    })
    void testHasActiveOverlapByCarCountsOnlyTheReservationsThatHoldTheCar(
            final String status, final boolean expected) {
        // 1. Arrange
        insertDatedReservation(status, TAKEN_FROM, TAKEN_UNTIL, null, null);

        // 2. Act
        final boolean overlaps = dao.hasActiveOverlapByCar(carId, TAKEN_FROM, TAKEN_UNTIL);

        // 3. Assert
        Assertions.assertEquals(expected, overlaps);
    }

    @Test
    void testHasActiveOverlapByCarExcludingIgnoresTheReservationBeingEdited() {
        // 1. Arrange
        final long editedId = insertDatedReservation("pending", TAKEN_FROM, TAKEN_UNTIL, null, null);

        // 2. Act
        final boolean overlaps = dao.hasActiveOverlapByCarExcluding(carId, TAKEN_FROM, TAKEN_UNTIL, editedId);

        // 3. Assert
        Assertions.assertFalse(overlaps);
    }

    @Test
    void testHasActiveOverlapByCarExcludingSeesTheOtherReservations() {
        // 1. Arrange
        insertDatedReservation("accepted", TAKEN_FROM, TAKEN_UNTIL, null, null);
        final long editedId = insertDatedReservation(
                "pending", TAKEN_UNTIL, TAKEN_UNTIL.plusDays(2), null, null);

        // 2. Act
        final boolean overlaps =
                dao.hasActiveOverlapByCarExcluding(carId, TAKEN_FROM, TAKEN_UNTIL, editedId);

        // 3. Assert
        Assertions.assertTrue(overlaps);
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

    @ParameterizedTest
    @CsvSource({"FOUR, 1", "FIVE, 0"})
    void testGetRiderReservationCardsKeepsTheCarsThatReachTheMinimumRating(
            final MinimumRating minimumRating, final long expected) {
        // 1.Arrange — a reservation of a manual car rated 4.20
        jdbcTemplate.update("UPDATE cars SET rating_avg = 4.20, transmission = 'MANUAL' WHERE id = ?", carId);
        createAcceptedReservation(
                OffsetDateTime.parse("2026-06-10T12:00:00Z"), OffsetDateTime.parse("2026-06-12T12:00:00Z"));
        final ReservationSearchCriteria criteria = ReservationSearchCriteria.builder()
                .riderId(riderId).pageSize(10).transmissions(List.of(Car.Transmission.MANUAL))
                .minimumRatings(List.of(minimumRating)).build();

        // 2.Act
        final Page<ReservationCard> page = dao.getRiderReservationCards(criteria);

        // 3.Assert
        Assertions.assertEquals(expected, page.getTotalItems());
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

    // --- Lock-and-refresh: the locked write must decide on the current row, not on the copy the
    // persistence context already holds. Each test loads the reservation first, then changes the row with
    // JDBC (as another committed transaction would) and calls the locked DAO method.

    @Test
    void testUpdateRiderPendingReservationPeriodRejectsAReceiptAttachedAfterLoading() {
        // 1. Arrange — the payment proof arrived in another request after this one loaded the reservation
        final long reservationId = loadedPendingReservation();
        final long receiptId = insertStoredFile("paid-meanwhile.pdf");
        jdbcTemplate.update("UPDATE reservations SET payment_receipt_file_id = ? WHERE id = ?", receiptId, reservationId);
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        // 2. Act
        dao.updateRiderPendingReservationPeriod(
                reservationId, riderId, now.plusDays(20), now.plusDays(22), new BigDecimal("300.00"));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0, new BigDecimal("100.00").compareTo(jdbcTemplate.queryForObject(
                "SELECT total_price FROM reservations WHERE id = ?", BigDecimal.class, reservationId)));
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
        dao.cancelPendingMissingPaymentProofIfEligible(reservationId, now);
        em.flush();

        // 3. Assert
        Assertions.assertEquals("accepted", statusOf(reservationId));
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
        dao.updateRiderPendingReservationPeriod(
                reservationId, riderId, now.plusDays(20), now.plusDays(22), new BigDecimal("300.00"));
        em.flush();

        // 3. Assert
        Assertions.assertEquals(0, new BigDecimal("100.00").compareTo(jdbcTemplate.queryForObject(
                "SELECT total_price FROM reservations WHERE id = ?", BigDecimal.class, reservationId)));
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
        final OffsetDateTime deadline = OffsetDateTime.parse("2026-06-11T12:00:00Z");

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
        final OffsetDateTime deadline = OffsetDateTime.parse("2040-06-01T12:00:00Z");

        // 2. Act
        dao.updateParticipantCancellationWithRefundMeta(reservationId, Reservation.Status.CANCELLED_BY_OWNER, deadline);
        em.flush();

        // 3. Assert — without a deadline the overdue-refund sweep would never pick it up
        Assertions.assertEquals(deadline.toInstant(), jdbcTemplate.queryForObject(
                "SELECT refund_proof_deadline_at FROM reservations WHERE id = ?", OffsetDateTime.class, reservationId)
                .toInstant());
    }

    @Test
    void testParticipantCancellationOfAnUnpaidReservationNeedsNoRefund() {
        // 1. Arrange
        final long reservationId = loadedPendingReservation();
        final OffsetDateTime deadline = OffsetDateTime.parse("2040-06-01T12:00:00Z");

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

    @Test
    void testCreateReservationForCarStoresThePendingRow() {
        // 1. Arrange
        final OffsetDateTime start = OffsetDateTime.parse("2026-07-01T13:00:00Z");
        final OffsetDateTime end = OffsetDateTime.parse("2026-07-03T21:00:00Z");
        final OffsetDateTime deadline = OffsetDateTime.parse("2026-06-02T12:00:00Z");

        // 2. Act
        final Reservation created = dao.createReservationForCar(
                riderId, carId, start, end, Reservation.Status.PENDING, new BigDecimal("300.00"), deadline);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(
                List.of(riderId, carId, "pending", "300.00", deadline.toInstant()),
                jdbcTemplate.queryForObject(
                        "SELECT rider_id, car_id, status, total_price, payment_proof_deadline_at "
                                + "FROM reservations WHERE id = ?",
                        (rs, i) -> List.of(
                                rs.getLong(1), rs.getLong(2), rs.getString(3),
                                rs.getBigDecimal(4).setScale(2).toPlainString(),
                                rs.getObject(5, OffsetDateTime.class).toInstant()),
                        created.getId()));
    }

    @Test
    void testGetRiderReservationCardsReturnsTheRowsOfTheSecondPage() {
        // 1. Arrange — three reservations by price: 100, 200, 300
        final long cheapest = insertReservation("pending", false, null, null);
        final long middle = insertReservation("pending", false, null, null);
        final long dearest = insertReservation("pending", false, null, null);
        jdbcTemplate.update("UPDATE reservations SET total_price = 200 WHERE id = ?", middle);
        jdbcTemplate.update("UPDATE reservations SET total_price = 300 WHERE id = ?", dearest);
        final ReservationSearchCriteria secondPageOfTwo = ReservationSearchCriteria.builder()
                .riderId(riderId).page(1).pageSize(2).sortOrder(SortOrder.PRICE_ASC).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getRiderReservationCards(secondPageOfTwo);

        // 3. Assert — the first page holds the two cheaper ones
        Assertions.assertEquals(List.of(dearest),
                page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @Test
    void testGetRiderReservationCardsCountsEveryRowOnAnyPage() {
        // 1. Arrange
        insertReservation("pending", false, null, null);
        insertReservation("pending", false, null, null);
        insertReservation("pending", false, null, null);
        final ReservationSearchCriteria secondPageOfTwo = ReservationSearchCriteria.builder()
                .riderId(riderId).page(1).pageSize(2).sortOrder(SortOrder.PRICE_ASC).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getRiderReservationCards(secondPageOfTwo);

        // 3. Assert
        Assertions.assertEquals(3L, page.getTotalItems());
    }

    @Test
    void testGetRiderReservationCardsKeepsOnlyTheRequestedStatuses() {
        // 1. Arrange
        insertReservation("pending", false, null, null);
        final long accepted = insertReservation("accepted", false, null, null);
        final ReservationSearchCriteria acceptedOnly = ReservationSearchCriteria.builder()
                .riderId(riderId).pageSize(10).statusFilters(List.of(Reservation.Status.ACCEPTED)).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getRiderReservationCards(acceptedOnly);

        // 3. Assert
        Assertions.assertEquals(List.of(accepted),
                page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @ParameterizedTest
    @CsvSource({"brandx, 1", "brandx modelx, 1", "modelx brandx, 0"})
    void testGetRiderReservationCardsFindsTheTextInTheBrandAndTheModel(final String query, final long found) {
        // 1. Arrange
        insertReservation("pending", false, null, null);
        final ReservationSearchCriteria criteria = ReservationSearchCriteria.builder()
                .riderId(riderId).pageSize(10).textQuery(query).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getRiderReservationCards(criteria);

        // 3. Assert
        Assertions.assertEquals(found, page.getTotalItems());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testGetOwnerReservationCardsTellsIfTheReservationOwesARefund(final boolean refundRequired) {
        // 1. Arrange
        insertReservation("cancelled_by_owner", refundRequired, null, null);
        final ReservationSearchCriteria criteria = ReservationSearchCriteria.builder()
                .ownerId(ownerId).pageSize(10).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getOwnerReservationCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(refundRequired),
                page.getContent().stream().map(ReservationCard::isPaymentRefundRequired).toList());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testGetOwnerReservationCardsTellsIfTheRefundReceiptIsUploaded(final boolean receiptUploaded) {
        // 1. Arrange
        insertReservation("cancelled_by_owner", true, receiptUploaded ? insertStoredFile("refund.pdf") : null, null);
        final ReservationSearchCriteria criteria = ReservationSearchCriteria.builder()
                .ownerId(ownerId).pageSize(10).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getOwnerReservationCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(receiptUploaded),
                page.getContent().stream().map(ReservationCard::hasRefundReceipt).toList());
    }

    @Test
    void testGetOwnerReservationCardsReturnsTheRowsOfTheSecondPage() {
        // 1. Arrange
        final long dearest = insertPricedReservation("300");
        insertPricedReservation("100");
        insertPricedReservation("200");
        final ReservationSearchCriteria secondPageOfTwo = ReservationSearchCriteria.builder()
                .ownerId(ownerId).page(1).pageSize(2).sortOrder(SortOrder.PRICE_ASC).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getOwnerReservationCards(secondPageOfTwo);

        // 3. Assert — the first page holds the two cheaper ones
        Assertions.assertEquals(List.of(dearest),
                page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @Test
    void testGetOwnerReservationCardsCountsEveryRowOnAnyPage() {
        // 1. Arrange
        insertReservation("pending", false, null, null);
        insertReservation("pending", false, null, null);
        insertReservation("pending", false, null, null);
        final ReservationSearchCriteria secondPageOfTwo = ReservationSearchCriteria.builder()
                .ownerId(ownerId).page(1).pageSize(2).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getOwnerReservationCards(secondPageOfTwo);

        // 3. Assert
        Assertions.assertEquals(3L, page.getTotalItems());
    }

    @Test
    void testGetOwnerReservationCardsListsTheNewestFirstByDefault() {
        // 1. Arrange — the row with the lower id is the newer one
        final long newest = insertReservationCreatedAt(OffsetDateTime.parse("2026-03-02T10:00:00Z"));
        final long oldest = insertReservationCreatedAt(OffsetDateTime.parse("2026-03-01T10:00:00Z"));
        final ReservationSearchCriteria unsorted =
                ReservationSearchCriteria.builder().ownerId(ownerId).pageSize(10).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getOwnerReservationCards(unsorted);

        // 3. Assert
        Assertions.assertEquals(List.of(newest, oldest),
                page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @Test
    void testGetOwnerReservationCardsLeavesOutTheCarsOfOtherOwners() {
        // 1. Arrange
        final long own = insertReservation("pending", false, null, null);
        insertReservationOnTheCarOfAnotherOwner();
        final ReservationSearchCriteria ofTheOwner =
                ReservationSearchCriteria.builder().ownerId(ownerId).pageSize(10).build();

        // 2. Act
        final Page<ReservationCard> page = dao.getOwnerReservationCards(ofTheOwner);

        // 3. Assert
        Assertions.assertEquals(List.of(own),
                page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @Test
    void testFindAllReservationCardsReturnsTheRowsOfTheSecondPage() {
        // 1. Arrange
        final long dearest = insertPricedReservation("300");
        insertPricedReservation("100");
        insertPricedReservation("200");
        final ReservationSearchCriteria secondPageOfTwo = ReservationSearchCriteria.builder()
                .page(1).pageSize(2).sortOrder(SortOrder.PRICE_ASC).build();

        // 2. Act
        final Page<ReservationCard> page = dao.findAllReservationCards(secondPageOfTwo);

        // 3. Assert — the first page holds the two cheaper ones
        Assertions.assertEquals(List.of(dearest),
                page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @Test
    void testFindAllReservationCardsCountsEveryRowOnAnyPage() {
        // 1. Arrange
        insertReservation("pending", false, null, null);
        insertReservation("pending", false, null, null);
        insertReservation("pending", false, null, null);
        final ReservationSearchCriteria secondPageOfTwo =
                ReservationSearchCriteria.builder().page(1).pageSize(2).build();

        // 2. Act
        final Page<ReservationCard> page = dao.findAllReservationCards(secondPageOfTwo);

        // 3. Assert
        Assertions.assertEquals(3L, page.getTotalItems());
    }

    @Test
    void testFindAllReservationCardsListsTheCarsOfEveryOwnerNewestFirst() {
        // 1. Arrange — the row with the lower id is the newer one
        final long newest = insertReservationCreatedAt(OffsetDateTime.parse("2099-03-02T10:00:00Z"));
        final long ofAnotherOwner = insertReservationOnTheCarOfAnotherOwner();
        final ReservationSearchCriteria unsorted = ReservationSearchCriteria.builder().pageSize(10).build();

        // 2. Act
        final Page<ReservationCard> page = dao.findAllReservationCards(unsorted);

        // 3. Assert
        Assertions.assertEquals(List.of(newest, ofAnotherOwner),
                page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @Test
    void testFindAllReservationCardsKeepsOnlyTheRequestedStatuses() {
        // 1. Arrange
        insertReservation("pending", false, null, null);
        final long accepted = insertReservation("accepted", false, null, null);
        final ReservationSearchCriteria acceptedOnly = ReservationSearchCriteria.builder()
                .pageSize(10).statusFilters(List.of(Reservation.Status.ACCEPTED)).build();

        // 2. Act
        final Page<ReservationCard> page = dao.findAllReservationCards(acceptedOnly);

        // 3. Assert
        Assertions.assertEquals(List.of(accepted),
                page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @Test
    void testMarkCarReturnedStoresTheReturnOfAnEndedReservation() {
        // 1. Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-25T12:00:00Z");
        clock.fixAt(now.toInstant());
        final long reservationId = insertDatedReservation("started", TAKEN_FROM, TAKEN_UNTIL, null, null);

        // 2. Act
        dao.markCarReturned(reservationId, ownerId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM reservations WHERE id = ? AND car_returned = TRUE AND car_returned_at = ?",
                Integer.class, reservationId, now));
    }

    @Test
    void testMarkCarReturnedIgnoresSomeoneWhoDoesNotOwnTheCar() {
        // 1. Arrange
        clock.fixAt(Instant.parse("2026-06-25T12:00:00Z"));
        final long reservationId = insertDatedReservation("started", TAKEN_FROM, TAKEN_UNTIL, null, null);

        // 2. Act
        dao.markCarReturned(reservationId, riderId);
        em.flush();

        // 3. Assert
        Assertions.assertEquals(Boolean.FALSE, jdbcTemplate.queryForObject(
                "SELECT car_returned FROM reservations WHERE id = ?", Boolean.class, reservationId));
    }

    @Test
    void testUpdateReservationStatusStoresTheNewStatus() {
        // 1. Arrange
        final long reservationId = insertDatedReservation("started", TAKEN_FROM, TAKEN_UNTIL, null, null);

        // 2. Act
        dao.updateReservationStatus(reservationId, Reservation.Status.FINISHED);
        em.flush();

        // 3. Assert
        Assertions.assertEquals("finished", statusOf(reservationId));
    }

    @ParameterizedTest
    @CsvSource({"150, 250, 200", "200, 200, 200"})
    void testFindAllReservationCardsKeepsOnlyTheTotalsInsideThePriceRange(
            final BigDecimal min, final BigDecimal max, final BigDecimal expected) {
        // 1. Arrange
        insertPricedReservation("100");
        final long inRange = insertPricedReservation(expected.toPlainString());
        insertPricedReservation("300");
        final ReservationSearchCriteria criteria = ReservationSearchCriteria.builder()
                .pageSize(10).minPrice(min).maxPrice(max).build();

        // 2. Act
        final Page<ReservationCard> page = dao.findAllReservationCards(criteria);

        // 3. Assert
        Assertions.assertEquals(
                List.of(inRange), page.getContent().stream().map(ReservationCard::getReservationId).toList());
    }

    @Test
    void testFindAllReservationCardsKeepsOnlyTheReservationsOfTheCar() {
        // 1. Arrange
        final long reservationId = insertReservation("accepted", false, null, null);
        final ReservationSearchCriteria ofTheCar =
                ReservationSearchCriteria.builder().pageSize(10).carId(carId).build();
        final ReservationSearchCriteria ofAnotherCar =
                ReservationSearchCriteria.builder().pageSize(10).carId(carId + 9999L).build();

        // 2. Act
        final Page<ReservationCard> own = dao.findAllReservationCards(ofTheCar);
        final Page<ReservationCard> other = dao.findAllReservationCards(ofAnotherCar);

        // 3. Assert
        Assertions.assertEquals(
                List.of(reservationId), own.getContent().stream().map(ReservationCard::getReservationId).toList());
        Assertions.assertEquals(0, other.getTotalItems());
    }

    private long insertPricedReservation(final String totalPrice) {
        final long reservationId = insertReservation("pending", false, null, null);
        jdbcTemplate.update(
                "UPDATE reservations SET total_price = ? WHERE id = ?", new BigDecimal(totalPrice), reservationId);
        return reservationId;
    }

    private long insertReservationCreatedAt(final OffsetDateTime createdAt) {
        final long reservationId = insertReservation("pending", false, null, null);
        jdbcTemplate.update("UPDATE reservations SET created_at = ? WHERE id = ?", createdAt, reservationId);
        return reservationId;
    }

    private long insertReservationOnTheCarOfAnotherOwner() {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, member_since) VALUES (?, ?, ?, CURRENT_DATE)",
                "owner-2@test.com", "Other", "Owner");
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, status, "
                        + "model_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, "owner-2@test.com"),
                "RES002", "MANUAL", "GASOLINE", "active",
                jdbcTemplate.queryForObject("SELECT model_id FROM cars WHERE id = ?", Long.class, carId),
                now, now);
        final long reservationId = insertReservation("pending", false, null, null);
        jdbcTemplate.update(
                "UPDATE reservations SET car_id = (SELECT id FROM cars WHERE plate = 'RES002') WHERE id = ?",
                reservationId);
        return reservationId;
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

    @ParameterizedTest
    @CsvSource({
        "rider, pending,            false, false, true",
        "owner, pending,            false, false, true",
        "rider, accepted,           false, false, true",
        "owner, accepted,           false, false, true",
        "rider, finished,           false, false, false",
        "owner, finished,           false, false, false",
        "rider, cancelled_by_owner, true,  false, true",
        "owner, cancelled_by_owner, true,  false, true",
        "rider, cancelled_by_admin, true,  false, true",
        "owner, cancelled_by_admin, true,  false, true",
        "owner, cancelled_by_admin, true,  true,  false",
        "owner, cancelled_by_admin, false, false, false",
        "rider, cancelled_by_rider, true,  true,  false",
        "owner, cancelled_by_rider, true,  true,  false"
    })
    void testHasActiveReservationsOrPendingRefundsHoldsBothSidesUntilTheReservationIsSettled(
            final String side, final String status, final boolean refundRequired, final boolean receiptUploaded,
            final boolean expected) {
        // 1. Arrange
        insertReservation(status, refundRequired, receiptUploaded ? insertStoredFile("refund.pdf") : null,
                refundRequired ? OffsetDateTime.parse("2026-06-10T00:00:00Z") : null);

        // 2. Act
        final boolean blocked = dao.hasActiveReservationsOrPendingRefunds("rider".equals(side) ? riderId : ownerId);

        // 3. Assert
        Assertions.assertEquals(expected, blocked);
    }

    @ParameterizedTest
    @CsvSource({
        "pending, true",
        "accepted, true",
        "started, true",
        "finished, false",
        "cancelled_by_rider, false"
    })
    void testHasBlockingByCarIdIsTrueWhileAReservationHoldsTheCar(final String status, final boolean expected) {
        // 1. Arrange
        insertReservation(status, false, null, null);

        // 2. Act
        final boolean blocked = dao.hasBlockingByCarId(carId);

        // 3. Assert
        Assertions.assertEquals(expected, blocked);
    }

    @ParameterizedTest
    @CsvSource({
        "pending, true",
        "accepted, false",
        "started, false",
        "cancelled_by_rider, false"
    })
    void testHasPendingByCarIdIsTrueOnlyForAReservationWaitingForItsPayment(
            final String status, final boolean expected) {
        // 1. Arrange
        insertReservation(status, false, null, null);

        // 2. Act
        final boolean pending = dao.hasPendingByCarId(carId);

        // 3. Assert
        Assertions.assertEquals(expected, pending);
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
