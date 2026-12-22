package ar.edu.itba.paw.services.reservation;


import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.reservation.CarEarningsSummary;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderCarReturnEmailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderReviewInviteEmailPayload;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.util.ReservationMailComposer;

/**
 * Coverage for the reservation lifecycle sweeps: one failing row never stops the rows after it.
 */
@ExtendWith(MockitoExtension.class)
class ReservationLifecycleSchedulerServiceImplTest {

    private static final long RIDER_ID = 200L;
    private static final long OWNER_ID = 100L;
    private static final long RESERVATION_ID = 300L;

    @Mock
    // Architectural rule: this service no longer touches ReservationDao; tests mock
    // ReservationService (the sole DAO owner) instead.
    private ReservationService reservationService;

    @Mock
    private ReservationAvailabilityService reservationAvailabilityService;

    @Mock
    private ReservationTimingPolicy reservationTimingPolicy;

    @Mock
    private ReservationMailComposer mailComposer;

    @Mock
    private ReservationLifecycleRowProcessor lifecycleRowProcessor;

    @Mock
    private CarService carService;

    private ReservationLifecycleSchedulerServiceImpl schedulerService;

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-04-20T12:00:00Z");
    private static final OffsetDateTime REVIEW_CUTOFF = OffsetDateTime.parse("2026-04-05T12:00:00Z");
    private static final OffsetDateTime TOMORROW_START = OffsetDateTime.parse("2026-04-21T03:00:00Z");
    private static final OffsetDateTime TOMORROW_END = OffsetDateTime.parse("2026-04-22T03:00:00Z");
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-04-01T10:00:00Z");
    private static final OffsetDateTime END = OffsetDateTime.parse("2026-04-05T18:00:00Z");
    private static final OffsetDateTime CREATED = OffsetDateTime.parse("2026-03-01T10:00:00Z");
    private static final OffsetDateTime UPDATED = OffsetDateTime.parse("2026-04-05T10:00:00Z");

    private static Reservation finishedReservation(final long reservationId) {
        final Car car = Car.builder()
                .owner(User.identities(OWNER_ID, "o@test.com", "O", "Owner")).plate("AB123CD")
                .powertrain(Car.Powertrain.GASOLINE).transmission(Car.Transmission.MANUAL)
                .build();
        return Reservation.builder()
                .id(reservationId)
                .rider(User.identities(RIDER_ID, "r@test.com", "R", "Rider"))
                .car(car)
                .startDate(START)
                .endDate(END)
                .status(Reservation.Status.FINISHED)
                .createdAt(CREATED)
                .updatedAt(UPDATED)
                .totalPrice(new BigDecimal("100"))
                .carReturned(true)
                .build();
    }

    @BeforeEach
    void setUp() {
        schedulerService = new ReservationLifecycleSchedulerServiceImpl(
                reservationService,
                reservationAvailabilityService,
                reservationTimingPolicy,
                mailComposer,
                lifecycleRowProcessor,
                Clock.fixed(NOW.toInstant(), ZoneOffset.UTC),
                carService);
    }

 

    @Test
    void testDispatchReviewAutoSkipsProcessesRemainingRowsWhenOneRowFails() {
        // 1. Arrange — two rider candidates: the row processor fails on the first one and
        // succeeds on the second; there are no owner candidates. A per-row failure must not
        // abort the batch, so exactly one auto-skip is counted.
        final long failingReservationId = RESERVATION_ID;
        final long succeedingReservationId = RESERVATION_ID + 1;
        Mockito.when(reservationTimingPolicy.getReviewAutoSkipDays()).thenReturn(15);
        final Reservation failing = finishedReservation(failingReservationId);
        final Reservation succeeding = finishedReservation(succeedingReservationId);
        Mockito.when(reservationService.findReservationsForRiderReviewAutoSkip(REVIEW_CUTOFF))
                .thenReturn(List.of(failing, succeeding));
        Mockito.when(reservationService.findReservationsForOwnerReviewAutoSkip(REVIEW_CUTOFF))
                .thenReturn(List.of());
        Mockito.doThrow(new RiderReservationException("err"))
                .when(lifecycleRowProcessor).autoSkipRiderReview(RIDER_ID, failingReservationId);

        // 2. Act
        final int processed = schedulerService.dispatchReviewAutoSkips();

        // 3. Assert — the failed first row is skipped, the second row still gets processed.
        Assertions.assertEquals(1, processed);
    }

    @Test
    void testDispatchReservationReminderEmailsReturnsQueuedCountWhenPayloadPresentAndClaimed() {
        // 1. Arrange — one candidate whose payload builds fine and whose claim succeeds.
        final Reservation reservation = finishedReservation(RESERVATION_ID);
        final ReservationMailPayload payload = reminderPayload(RESERVATION_ID);
        Mockito.when(reservationService.findReminderReservations(
                TOMORROW_START, TOMORROW_END))
                .thenReturn(List.of(reservation));
        Mockito.when(reservationAvailabilityService.findEffectivePickupAvailabilitiesForReservations(
                List.of(RESERVATION_ID)))
                .thenReturn(Map.of());
        // No pickup row: the availability lookup returned none for this reservation.
        Mockito.when(mailComposer.buildReservationReminderPayload(reservation, null))
                .thenReturn(Optional.of(payload));
        Mockito.when(lifecycleRowProcessor.claimPickupReminder(RESERVATION_ID)).thenReturn(true);

        // 2. Act
        final int queued = schedulerService.dispatchReservationReminderEmails();

        // 3. Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testDispatchReservationReminderEmailsReturnsZeroWhenPayloadCannotBeBuilt() {
        // 1. Arrange — the candidate is missing rider/car/owner data, so no payload can be
        // built and nothing is claimed or queued.
        final Reservation reservation = finishedReservation(RESERVATION_ID);
        Mockito.when(reservationService.findReminderReservations(
                TOMORROW_START, TOMORROW_END))
                .thenReturn(List.of(reservation));
        Mockito.when(reservationAvailabilityService.findEffectivePickupAvailabilitiesForReservations(
                List.of(RESERVATION_ID)))
                .thenReturn(Map.of());
        // No pickup row: the availability lookup returned none for this reservation.
        Mockito.when(mailComposer.buildReservationReminderPayload(reservation, null))
                .thenReturn(Optional.empty());

        // 2. Act
        final int queued = schedulerService.dispatchReservationReminderEmails();

        // 3. Assert
        Assertions.assertEquals(0, queued);
    }

    @Test
    void testDispatchReservationReminderEmailsQueuesTheNextRowWhenAClaimFails() {
        // 1. Arrange
        final Reservation failing = finishedReservation(RESERVATION_ID);
        final Reservation succeeding = finishedReservation(RESERVATION_ID + 1);
        Mockito.when(reservationService.findReminderReservations(
                TOMORROW_START, TOMORROW_END))
                .thenReturn(List.of(failing, succeeding));
        Mockito.when(reservationAvailabilityService.findEffectivePickupAvailabilitiesForReservations(
                List.of(RESERVATION_ID, RESERVATION_ID + 1)))
                .thenReturn(Map.of());
        Mockito.when(mailComposer.buildReservationReminderPayload(failing, null))
                .thenReturn(Optional.of(reminderPayload(RESERVATION_ID)));
        Mockito.when(mailComposer.buildReservationReminderPayload(succeeding, null))
                .thenReturn(Optional.of(reminderPayload(RESERVATION_ID + 1)));
        Mockito.when(lifecycleRowProcessor.claimPickupReminder(RESERVATION_ID))
                .thenThrow(new IllegalStateException("lock timeout"));
        Mockito.when(lifecycleRowProcessor.claimPickupReminder(RESERVATION_ID + 1)).thenReturn(true);

        // 2. Act
        final int queued = schedulerService.dispatchReservationReminderEmails();

        // 3. Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testDispatchReturnReminderEmailsQueuesTheNextRowWhenAPayloadFails() {
        // 1. Arrange
        final Reservation failing = finishedReservation(RESERVATION_ID);
        final Reservation succeeding = finishedReservation(RESERVATION_ID + 1);
        Mockito.when(reservationTimingPolicy.getReturnReminderHoursBeforeCheckout()).thenReturn(24);
        Mockito.when(reservationService.findReservationsForReturnReminderEmail(
                NOW, 24))
                .thenReturn(List.of(failing, succeeding));
        Mockito.when(mailComposer.buildRiderCarReturnPayload(failing, null))
                .thenThrow(new IllegalStateException("broken row"));
        Mockito.when(mailComposer.buildRiderCarReturnPayload(succeeding, null)).thenReturn(Optional.of(returnPayload()));
        Mockito.when(lifecycleRowProcessor.claimReturnReminder(RESERVATION_ID + 1)).thenReturn(true);

        // 2. Act
        final int queued = schedulerService.dispatchReturnReminderEmails();

        // 3. Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testDispatchReturnCheckoutEmailsQueuesTheNextRowWhenAClaimFails() {
        // 1. Arrange
        final Reservation failing = finishedReservation(RESERVATION_ID);
        final Reservation succeeding = finishedReservation(RESERVATION_ID + 1);
        Mockito.when(reservationService.findReservationsForReturnCheckoutEmail(NOW))
                .thenReturn(List.of(failing, succeeding));
        Mockito.when(mailComposer.buildRiderCarReturnPayload(failing, null)).thenReturn(Optional.of(returnPayload()));
        Mockito.when(mailComposer.buildRiderCarReturnPayload(succeeding, null)).thenReturn(Optional.of(returnPayload()));
        Mockito.when(lifecycleRowProcessor.claimReturnCheckout(RESERVATION_ID))
                .thenThrow(new IllegalStateException("lock timeout"));
        Mockito.when(lifecycleRowProcessor.claimReturnCheckout(RESERVATION_ID + 1)).thenReturn(true);

        // 2. Act
        final int queued = schedulerService.dispatchReturnCheckoutEmails();

        // 3. Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testGetCarEarningsSummaryAggregatesMetricsAndMergesCancelledBuckets() {
        // 1. Arrange
        final long carId = 42L;
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        final Car car = Car.builder()
                .id(carId)
                .owner(owner)
                .plate("AB123CD")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        Mockito.when(carService.getCarById(carId)).thenReturn(Optional.of(car));
        final OffsetDateTime nextStart = NOW.plusDays(3);
        Mockito.when(reservationService.countCarReservationsByStatus(OWNER_ID, carId))
                .thenReturn(Map.of(
                        Reservation.Status.PENDING.dbValue(), 1L,
                        Reservation.Status.ACCEPTED.dbValue(), 2L,
                        Reservation.Status.STARTED.dbValue(), 1L,
                        Reservation.Status.FINISHED.dbValue(), 3L,
                        Reservation.Status.CANCELLED_BY_RIDER.dbValue(), 2L,
                        Reservation.Status.CANCELLED_BY_OWNER.dbValue(), 1L));
        Mockito.when(reservationService.sumCarRevenueByStatuses(
                OWNER_ID, carId, List.of(
                        Reservation.Status.ACCEPTED, Reservation.Status.STARTED, Reservation.Status.FINISHED)))
                .thenReturn(new BigDecimal("18000"));
        Mockito.when(reservationService.sumCarRevenueByStatuses(
                OWNER_ID, carId, List.of(Reservation.Status.ACCEPTED, Reservation.Status.STARTED)))
                .thenReturn(new BigDecimal("7000"));
        Mockito.when(reservationService.sumCarFinishedBillableDays(OWNER_ID, carId)).thenReturn(9L);
        final OffsetDateTime monthStart = OffsetDateTime.parse("2026-04-01T00:00:00-03:00");
        final OffsetDateTime nextMonthStart = OffsetDateTime.parse("2026-05-01T00:00:00-03:00");
        Mockito.when(reservationService.countCarReservationsCreatedBetween(
                OWNER_ID, carId, monthStart, nextMonthStart)).thenReturn(4L);
        Mockito.when(reservationService.findCarNextActiveReservationDate(OWNER_ID, carId, NOW))
                .thenReturn(Optional.of(nextStart));

        // 2. Act
        final CarEarningsSummary summary = schedulerService.getCarEarningsSummary(carId);

        // 3. Assert
        Assertions.assertEquals(new BigDecimal("18000"), summary.getTotalEarnings());
        Assertions.assertEquals(new BigDecimal("7000"), summary.getPendingEarnings());
        Assertions.assertEquals(9L, summary.getTotalDaysRented());
        Assertions.assertEquals(4L, summary.getReservationsThisMonth());
        Assertions.assertEquals(Optional.of(nextStart), summary.getNextReservationDate());
        Assertions.assertEquals(1L, summary.getPendingReservations());
        Assertions.assertEquals(2L, summary.getAcceptedReservations());
        Assertions.assertEquals(1L, summary.getStartedReservations());
        Assertions.assertEquals(3L, summary.getFinishedReservations());
        Assertions.assertEquals(3L, summary.getCancelledReservations());
        Assertions.assertEquals(10L, summary.getTotalReservations());
    }

    @Test
    void testGetCarEarningsSummaryOfAMissingCarIsNotFound() {
        // 1. Arrange
        Mockito.when(carService.getCarById(42L)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class, () -> schedulerService.getCarEarningsSummary(42L));
    }

    @Test
    void testDispatchRiderReviewInviteEmailsQueuesTheNextRowWhenAClaimFails() {
        // 1. Arrange
        final Reservation failing = finishedReservation(RESERVATION_ID);
        final Reservation succeeding = finishedReservation(RESERVATION_ID + 1);
        Mockito.when(reservationService.findReservationsForRiderReviewInviteEmail(NOW))
                .thenReturn(List.of(failing, succeeding));
        Mockito.when(mailComposer.buildRiderReviewInvitePayload(failing)).thenReturn(Optional.of(invitePayload()));
        Mockito.when(mailComposer.buildRiderReviewInvitePayload(succeeding)).thenReturn(Optional.of(invitePayload()));
        Mockito.when(lifecycleRowProcessor.claimRiderReviewInvite(RESERVATION_ID))
                .thenThrow(new IllegalStateException("lock timeout"));
        Mockito.when(lifecycleRowProcessor.claimRiderReviewInvite(RESERVATION_ID + 1)).thenReturn(true);

        // 2. Act
        final int queued = schedulerService.dispatchRiderReviewInviteEmails();

        // 3. Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testFinishOverdueStartedReservationsKeepsGoingPastAFailingRow() {
        // 1. Arrange — three days of grace: the cutoff is three days before now
        final OffsetDateTime cutoff = NOW.minusDays(3);
        Mockito.when(reservationTimingPolicy.getAutoFinishDaysAfterEnd()).thenReturn(3);
        Mockito.when(reservationService.findStartedReservationIdsWithEndOnOrBefore(cutoff))
                .thenReturn(List.of(RESERVATION_ID, RESERVATION_ID + 1));
        Mockito.when(lifecycleRowProcessor.finishStartedIfOverdue(RESERVATION_ID, cutoff, NOW))
                .thenThrow(new IllegalStateException("lock timeout"));
        Mockito.when(lifecycleRowProcessor.finishStartedIfOverdue(RESERVATION_ID + 1, cutoff, NOW)).thenReturn(1);

        // 2. Act
        final int finished = schedulerService.finishOverdueStartedReservations();

        // 3. Assert
        Assertions.assertEquals(1, finished);
    }

    private static ReservationMailPayload reminderPayload(final long reservationId) {
        return ReservationMailPayload.builder()
                .recipientEmail("r@test.com")
                .riderFullName("R Rider")
                .reservationId(reservationId)
                .carId(1L)
                .vehicleLabel("Toyota Corolla")
                .startDate(START)
                .endDate(END)
                .riderMailLocale(Locale.ENGLISH)
                .ownerMailLocale(Locale.ENGLISH)
                .build();
    }

    private static RiderCarReturnEmailPayload returnPayload() {
        return RiderCarReturnEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("r@test.com")
                .riderFullName("R Rider")
                .vehicleLabel("Toyota Corolla")
                .reservationDetailPath("/my-reservations/300")
                .build();
    }

    private static RiderReviewInviteEmailPayload invitePayload() {
        return RiderReviewInviteEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("r@test.com")
                .riderFullName("R Rider")
                .vehicleLabel("Toyota Corolla")
                .reviewSectionPath("/my-reservations/300")
                .build();
    }
}
