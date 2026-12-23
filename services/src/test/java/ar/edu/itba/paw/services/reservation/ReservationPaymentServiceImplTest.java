package ar.edu.itba.paw.services.reservation;


import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.reservation.ReservationNotFoundException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.dto.reservation.PaymentConfirmation;
import ar.edu.itba.paw.models.dto.reservation.ReceiptAttachment;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.policy.PaymentReceiptUploadPolicy;
import ar.edu.itba.paw.policy.PaymentReceiptUploadPolicyImpl;
import ar.edu.itba.paw.util.ReservationMailComposer;
import ar.edu.itba.paw.util.ReservationServiceSupport;

import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.file.StoredFileService;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.user.UserService;

@ExtendWith(MockitoExtension.class)
class ReservationPaymentServiceImplTest {

    private static final long RIDER_ID = 10L;
    private static final long OWNER_ID = 20L;
    private static final long RESERVATION_ID = 30L;
    private static final long CAR_ID = 40L;
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-04-10T12:00:00Z");
    private static final byte[] PDF_BYTES = {0x25, 0x50, 0x44, 0x46, 0x2d}; // "%PDF-"

    @Mock
    private ReservationService reservationService;

    @Mock
    private UserService userService;

    @Mock
    private CarService carService;

    @Mock
    private StoredFileService storedFileService;

    @Mock
    private ReservationServiceSupport support;


    @Mock
    private ReservationMailComposer mailComposer;

    @Mock
    private ExpiredPaymentProofRowCanceller expiredPaymentProofRowCanceller;

    @Mock
    private ReservationSweepRowProcessor sweepRowProcessor;

    private ReservationPaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        final Environment environment = Mockito.mock(Environment.class);
        Mockito.when(environment.getProperty("app.upload.bytes-per-binary-megabyte", Integer.class))
                .thenReturn(1048576);
        Mockito.when(environment.getProperty("app.upload.max-payment-receipt-megabytes", Long.class))
                .thenReturn(5L);
        final PaymentReceiptUploadPolicy uploadPolicy = new PaymentReceiptUploadPolicyImpl(environment);
        paymentService = new ReservationPaymentServiceImpl(
                reservationService,
                userService,
                carService,
                storedFileService,
                uploadPolicy,
                support,
                mailComposer,
                expiredPaymentProofRowCanceller,
                sweepRowProcessor,
                Clock.fixed(NOW.toInstant(), ZoneOffset.UTC));
    }

    @Test
    void testAttachPaymentReceiptRejectsPastDeadline() {
        // 1. Arrange
        final Reservation pending = pendingReservation(
                OffsetDateTime.parse("2020-01-01T00:00:00Z"));
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(pending));

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.attachPaymentReceipt(
                        RIDER_ID, RESERVATION_ID, "proof.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_PAYMENT_PROOF_DEADLINE_PASSED, thrown.getMessageCode());
    }

    @Test
    void testAttachPaymentReceiptRejectsInvalidContentType() {
        // 1. Arrange — validation fails before any reservation lookup

        // 2. Act / 3. Assert
        final RiderReservationException thrown = Assertions.assertThrows(
                RiderReservationException.class,
                () -> paymentService.attachPaymentReceipt(
                        RIDER_ID, RESERVATION_ID, "proof.txt", "text/plain", new byte[] {1, 2, 3}));
        Assertions.assertEquals(MessageKeys.RESERVATION_PAYMENT_RECEIPT_INVALID, thrown.getMessageCode());
    }

    @Test
    void testAttachPaymentReceiptThrowsConflictWhenAttachFails() {
        // 1. Arrange — create succeeds, atomic attach loses (race / ineligible)
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        final StoredFile file = StoredFile.identified(
                99L, User.identities(RIDER_ID, "r@test.com", "R", "Rider"),
                "proof.pdf", "application/pdf", PDF_BYTES, null);
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(pending));
        givenBookable(activeCar());
        Mockito.when(storedFileService.create(RIDER_ID, "proof.pdf", "application/pdf", PDF_BYTES))
                .thenReturn(file);
        Mockito.when(reservationService.attachPaymentReceipt(RESERVATION_ID, RIDER_ID, 99L, NOW))
                .thenReturn(ReceiptAttachment.rejected());

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.attachPaymentReceipt(
                        RIDER_ID, RESERVATION_ID, "proof.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_PAYMENT_RECEIPT_CONFLICT, thrown.getMessageCode());
    }

    @Test
    void testAttachPaymentReceiptReportsAFirstReceipt() {
        // 1. Arrange
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        final StoredFile file = StoredFile.identified(
                99L, User.identities(RIDER_ID, "r@test.com", "R", "Rider"),
                "proof.pdf", "application/pdf", PDF_BYTES, null);
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(pending));
        givenBookable(activeCar());
        Mockito.when(storedFileService.create(RIDER_ID, "proof.pdf", "application/pdf", PDF_BYTES))
                .thenReturn(file);
        Mockito.when(reservationService.attachPaymentReceipt(RESERVATION_ID, RIDER_ID, 99L, NOW))
                .thenReturn(ReceiptAttachment.created());

        // 2. Act
        final boolean created = paymentService.attachPaymentReceipt(
                RIDER_ID, RESERVATION_ID, "proof.pdf", "application/pdf", PDF_BYTES);

        // 3. Assert
        Assertions.assertTrue(created);
    }

    @Test
    void testTheOwnerCannotAttachThePaymentReceiptOfTheRider() {
        // 1. Arrange
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID)).thenReturn(Optional.of(pending));

        // 2. Act / 3. Assert
        final ReservationNotFoundException thrown = Assertions.assertThrows(
                ReservationNotFoundException.class,
                () -> paymentService.attachPaymentReceipt(
                        OWNER_ID, RESERVATION_ID, "proof.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND, thrown.getMessageCode());
    }

    @Test
    void testTheRiderCannotAttachTheRefundReceiptOfTheOwner() {
        // 1. Arrange
        final Reservation cancelled = baseReservation(Reservation.Status.CANCELLED_BY_OWNER)
                .paymentRefundRequired(true)
                .build();
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(cancelled));

        // 2. Act / 3. Assert
        final ReservationNotFoundException thrown = Assertions.assertThrows(
                ReservationNotFoundException.class,
                () -> paymentService.attachRefundReceiptByOwner(
                        RIDER_ID, RESERVATION_ID, "refund.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND, thrown.getMessageCode());
    }

    @Test
    void testAttachPaymentReceiptReportsAReplacement() {
        // 1. Arrange
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        final StoredFile file = StoredFile.identified(
                99L, User.identities(RIDER_ID, "r@test.com", "R", "Rider"),
                "proof.pdf", "application/pdf", PDF_BYTES, null);
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(pending));
        givenBookable(activeCar());
        Mockito.when(storedFileService.create(RIDER_ID, "proof.pdf", "application/pdf", PDF_BYTES))
                .thenReturn(file);
        Mockito.when(reservationService.attachPaymentReceipt(RESERVATION_ID, RIDER_ID, 99L, NOW))
                .thenReturn(ReceiptAttachment.replacing(98L));

        // 2. Act
        final boolean created = paymentService.attachPaymentReceipt(
                RIDER_ID, RESERVATION_ID, "proof.pdf", "application/pdf", PDF_BYTES);

        // 3. Assert
        Assertions.assertFalse(created);
    }

    @Test
    void testAcceptWithPaymentReceiptReturnsTheAcceptedReservation() {
        // 1. Arrange
        final Reservation accepted = baseReservation(Reservation.Status.ACCEPTED).build();
        Mockito.when(reservationService.getRiderReservationById(RIDER_ID, RESERVATION_ID))
                .thenReturn(Optional.of(accepted));
        givenBookable(activeCar());
        Mockito.when(reservationService.acceptWithPaymentReceipt(RESERVATION_ID, RIDER_ID, NOW))
                .thenReturn(PaymentConfirmation.ACCEPTED);

        // 2. Act
        final Reservation result = paymentService.acceptWithPaymentReceipt(RIDER_ID, RESERVATION_ID);

        // 3. Assert
        Assertions.assertEquals(Reservation.Status.ACCEPTED, result.getStatus());
    }

    @Test
    void testAcceptWithPaymentReceiptRequiresTheReceipt() {
        // 1. Arrange
        givenPendingAndBookable();
        Mockito.when(reservationService.acceptWithPaymentReceipt(RESERVATION_ID, RIDER_ID, NOW))
                .thenReturn(PaymentConfirmation.RECEIPT_MISSING);

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.acceptWithPaymentReceipt(RIDER_ID, RESERVATION_ID));
        Assertions.assertEquals(MessageKeys.RESERVATION_PAYMENT_RECEIPT_REQUIRED, thrown.getMessageCode());
    }

    @Test
    void testAcceptWithPaymentReceiptRejectsAReservationThatIsNotPending() {
        // 1. Arrange
        givenPendingAndBookable();
        Mockito.when(reservationService.acceptWithPaymentReceipt(RESERVATION_ID, RIDER_ID, NOW))
                .thenReturn(PaymentConfirmation.NOT_PENDING);

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.acceptWithPaymentReceipt(RIDER_ID, RESERVATION_ID));
        Assertions.assertEquals(MessageKeys.RESERVATION_ACCEPT_NOT_PENDING, thrown.getMessageCode());
    }

    @Test
    void testAcceptWithPaymentReceiptRejectsAPastDeadline() {
        // 1. Arrange
        givenPendingAndBookable();
        Mockito.when(reservationService.acceptWithPaymentReceipt(RESERVATION_ID, RIDER_ID, NOW))
                .thenReturn(PaymentConfirmation.DEADLINE_PASSED);

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.acceptWithPaymentReceipt(RIDER_ID, RESERVATION_ID));
        Assertions.assertEquals(MessageKeys.RESERVATION_PAYMENT_PROOF_DEADLINE_PASSED, thrown.getMessageCode());
    }

    @Test
    void testAttachPaymentReceiptStoresTheReceiptOfACarItsOwnerPaused() {
        // 1. Arrange — the owner paused the car after the booking
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        final StoredFile file = StoredFile.identified(
                99L, User.identities(RIDER_ID, "r@test.com", "R", "Rider"),
                "proof.pdf", "application/pdf", PDF_BYTES, null);
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(pending));
        givenBookable(carWithStatus(Car.Status.PAUSED));
        Mockito.when(storedFileService.create(RIDER_ID, "proof.pdf", "application/pdf", PDF_BYTES))
                .thenReturn(file);
        Mockito.when(reservationService.attachPaymentReceipt(RESERVATION_ID, RIDER_ID, 99L, NOW))
                .thenReturn(ReceiptAttachment.created());

        // 2. Act
        final boolean created = paymentService.attachPaymentReceipt(
                RIDER_ID, RESERVATION_ID, "proof.pdf", "application/pdf", PDF_BYTES);

        // 3. Assert
        Assertions.assertTrue(created);
    }

    @Test
    void testAcceptWithPaymentReceiptAcceptsTheReservationOfACarItsOwnerPaused() {
        // 1. Arrange
        final Reservation accepted = baseReservation(Reservation.Status.ACCEPTED).build();
        Mockito.when(reservationService.getRiderReservationById(RIDER_ID, RESERVATION_ID))
                .thenReturn(Optional.of(accepted));
        givenBookable(carWithStatus(Car.Status.PAUSED));
        Mockito.when(reservationService.acceptWithPaymentReceipt(RESERVATION_ID, RIDER_ID, NOW))
                .thenReturn(PaymentConfirmation.ACCEPTED);

        // 2. Act
        final Reservation result = paymentService.acceptWithPaymentReceipt(RIDER_ID, RESERVATION_ID);

        // 3. Assert
        Assertions.assertEquals(Reservation.Status.ACCEPTED, result.getStatus());
    }

    @ParameterizedTest
    @EnumSource(value = Car.Status.class, names = {"ACTIVE", "PAUSED"}, mode = EnumSource.Mode.EXCLUDE)
    void testAttachPaymentReceiptRejectsACarOutOfTheMarket(final Car.Status status) {
        // 1. Arrange
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(pending));
        givenBookable(carWithStatus(status));

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.attachPaymentReceipt(
                        RIDER_ID, RESERVATION_ID, "proof.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_CAR_NOT_ACTIVE, thrown.getMessageCode());
    }

    @Test
    void testAttachPaymentReceiptRejectsABlockedOwner() {
        // 1. Arrange
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(pending));
        givenBookable(activeCar());
        Mockito.when(userService.isBlocked(OWNER_ID)).thenReturn(true);

        // 2. Act / 3. Assert
        final ReservationAccessDeniedException thrown = Assertions.assertThrows(
                ReservationAccessDeniedException.class,
                () -> paymentService.attachPaymentReceipt(
                        RIDER_ID, RESERVATION_ID, "proof.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_OWNER_BLOCKED, thrown.getMessageCode());
    }

    @Test
    void testAcceptWithPaymentReceiptRejectsABlockedRider() {
        // 1. Arrange
        final User blockedRider = User.identities(RIDER_ID, "r@test.com", "R", "Rider");
        blockedRider.block(UserBlockReason.ADMIN);
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        Mockito.when(reservationService.getRiderReservationById(RIDER_ID, RESERVATION_ID))
                .thenReturn(Optional.of(pending));
        Mockito.when(userService.getUserByIdForUpdate(RIDER_ID)).thenReturn(Optional.of(blockedRider));

        // 2. Act / 3. Assert
        final ReservationAccessDeniedException thrown = Assertions.assertThrows(
                ReservationAccessDeniedException.class,
                () -> paymentService.acceptWithPaymentReceipt(RIDER_ID, RESERVATION_ID));
        Assertions.assertEquals(MessageKeys.RESERVATION_RIDER_BLOCKED, thrown.getMessageCode());
    }

    @Test
    void testAttachRefundReceiptRejectsWrongStatus() {
        // 1. Arrange
        final Reservation accepted = baseReservation(Reservation.Status.ACCEPTED)
                .paymentRefundRequired(true)
                .build();
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(accepted));

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.attachRefundReceiptByOwner(
                        OWNER_ID, RESERVATION_ID, "refund.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_REFUND_RECEIPT_CONFLICT, thrown.getMessageCode());
    }

    @Test
    void testAttachRefundReceiptRejectsWhenNotRequired() {
        // 1. Arrange
        final Reservation cancelled = baseReservation(Reservation.Status.CANCELLED_BY_OWNER)
                .paymentRefundRequired(false)
                .build();
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(cancelled));

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.attachRefundReceiptByOwner(
                        OWNER_ID, RESERVATION_ID, "refund.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_REFUND_RECEIPT_CONFLICT, thrown.getMessageCode());
    }

    @Test
    void testAttachRefundReceiptThrowsConflictWhenAttachFails() {
        // 1. Arrange — create succeeds, atomic attach loses (race / ineligible)
        final Reservation cancelled = baseReservation(Reservation.Status.CANCELLED_BY_OWNER)
                .paymentRefundRequired(true)
                .build();
        final StoredFile file = StoredFile.identified(
                77L, User.identities(OWNER_ID, "o@test.com", "O", "Owner"),
                "refund.pdf", "application/pdf", PDF_BYTES, null);
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(cancelled));
        Mockito.when(storedFileService.create(OWNER_ID, "refund.pdf", "application/pdf", PDF_BYTES))
                .thenReturn(file);
        Mockito.when(reservationService.attachRefundReceipt(RESERVATION_ID, OWNER_ID, 77L, NOW))
                .thenReturn(ReceiptAttachment.rejected());

        // 2. Act / 3. Assert
        final ReservationConflictException thrown = Assertions.assertThrows(
                ReservationConflictException.class,
                () -> paymentService.attachRefundReceiptByOwner(
                        OWNER_ID, RESERVATION_ID, "refund.pdf", "application/pdf", PDF_BYTES));
        Assertions.assertEquals(MessageKeys.RESERVATION_REFUND_RECEIPT_CONFLICT, thrown.getMessageCode());
    }

    @Test
    void testAttachRefundReceiptStoresNothingWhenTheOwnerCannotBeLocked() {
        // 1. Arrange
        final IllegalStateException lockFailure = new IllegalStateException("lock timeout");
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenThrow(lockFailure);

        // 2. Act
        final IllegalStateException thrown = Assertions.assertThrows(
                IllegalStateException.class,
                () -> paymentService.attachRefundReceiptByOwner(
                        OWNER_ID, RESERVATION_ID, "refund.pdf", "application/pdf", PDF_BYTES));

        // 3. Assert
        Assertions.assertSame(lockFailure, thrown);
    }

    @Test
    void testUnblockOwnersWithoutOverdueRefundProofCountsTheOwnersItUnblocked() {
        // 1.Arrange — the second owner was unblocked by an admin in the meantime
        Mockito.when(reservationService.findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(NOW))
                .thenReturn(List.of(OWNER_ID, OWNER_ID + 1));
        Mockito.when(sweepRowProcessor.unblockOwnerIfNoOverdueRefundProof(OWNER_ID, NOW)).thenReturn(true);
        Mockito.when(sweepRowProcessor.unblockOwnerIfNoOverdueRefundProof(OWNER_ID + 1, NOW)).thenReturn(false);

        // 2.Act
        final int unblocked = paymentService.unblockOwnersWithoutOverdueRefundProof();

        // 3.Assert
        Assertions.assertEquals(1, unblocked);
    }

    @Test
    void testUnblockOwnersWithoutOverdueRefundProofGoesOnAfterAFailingOwner() {
        // 1.Arrange
        Mockito.when(reservationService.findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(NOW))
                .thenReturn(List.of(OWNER_ID, OWNER_ID + 1));
        Mockito.when(sweepRowProcessor.unblockOwnerIfNoOverdueRefundProof(OWNER_ID, NOW))
                .thenThrow(new IllegalStateException("lock timeout"));
        Mockito.when(sweepRowProcessor.unblockOwnerIfNoOverdueRefundProof(OWNER_ID + 1, NOW)).thenReturn(true);

        // 2.Act
        final int unblocked = paymentService.unblockOwnersWithoutOverdueRefundProof();

        // 3.Assert
        Assertions.assertEquals(1, unblocked);
    }

    @Test
    void testDispatchDuePaymentProofReminderEmailsQueuesTheNextRowWhenAPayloadFails() {
        // 1. Arrange
        final Reservation failing = baseReservation(Reservation.Status.PENDING).build();
        final Reservation succeeding = baseReservation(Reservation.Status.PENDING).id(RESERVATION_ID + 1).build();
        final ReservationMailPayload payload = ReservationMailPayload.builder()
                .recipientEmail("r@test.com")
                .riderFullName("R Rider")
                .reservationId(RESERVATION_ID + 1)
                .carId(1L)
                .vehicleLabel("Toyota Corolla")
                .startDate(OffsetDateTime.parse("2026-04-01T10:00:00Z"))
                .endDate(OffsetDateTime.parse("2026-04-05T18:00:00Z"))
                .riderMailLocale(Locale.ENGLISH)
                .ownerMailLocale(Locale.ENGLISH)
                .build();
        Mockito.when(reservationService.findReservationsWithDuePendingPaymentProof(NOW))
                .thenReturn(List.of(failing, succeeding));
        Mockito.when(mailComposer.buildDuePaymentProofReminder(failing))
                .thenThrow(new IllegalStateException("broken row"));
        Mockito.when(mailComposer.buildDuePaymentProofReminder(succeeding)).thenReturn(Optional.of(payload));
        Mockito.when(sweepRowProcessor.claimDuePaymentProofReminder(RESERVATION_ID + 1)).thenReturn(true);

        // 2. Act
        final int queued = paymentService.dispatchDuePaymentProofReminderEmails();

        // 3. Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testSweepRefundOverdueBlocksEligibleOwner() {
        // 1. Arrange
        final User owner = User.builder()
                .id(OWNER_ID)
                .email("o@test.com")
                .forename("O")
                .surname("Owner")
                .build();
        final Reservation overdue = baseReservation(Reservation.Status.CANCELLED_BY_OWNER)
                .paymentRefundRequired(true)
                .build();
        Mockito.when(reservationService.findReservationsWithOverdueRefundProof(NOW))
                .thenReturn(List.of(overdue));
        Mockito.when(support.resolveOwnerFromReservation(overdue)).thenReturn(Optional.of(owner));
        Mockito.when(sweepRowProcessor.blockOwnerForRefundOverdueIfEligible(OWNER_ID))
                .thenReturn(Optional.of(owner));

        // 2. Act
        final int blocked = paymentService.sweepRefundOverdueAndBlockOwners();

        // 3. Assert — contract: the sweep reports one blocked owner
        Assertions.assertEquals(1, blocked);
    }

    @Test
    void testSweepRefundOverdueReturnsZeroWhenBlockRollsBack() {
        // 1. Arrange
        final User owner = User.builder()
                .id(OWNER_ID)
                .email("o@test.com")
                .forename("O")
                .surname("Owner")
                .build();
        final Reservation overdue = baseReservation(Reservation.Status.CANCELLED_BY_OWNER)
                .paymentRefundRequired(true)
                .build();
        Mockito.when(reservationService.findReservationsWithOverdueRefundProof(NOW))
                .thenReturn(List.of(overdue));
        Mockito.when(support.resolveOwnerFromReservation(overdue)).thenReturn(Optional.of(owner));
        Mockito.when(sweepRowProcessor.blockOwnerForRefundOverdueIfEligible(OWNER_ID))
                .thenReturn(Optional.empty());

        // 2. Act
        final int blocked = paymentService.sweepRefundOverdueAndBlockOwners();

        // 3. Assert — contract: a rolled-back block is not counted
        Assertions.assertEquals(0, blocked);
    }

    @Test
    void testDispatchDueRefundProofReminderEmailsCountsTheRemindersItClaimed() {
        // 1. Arrange — another run already claimed the second reservation
        final Reservation due = baseReservation(Reservation.Status.CANCELLED_BY_OWNER).build();
        final Reservation taken = baseReservation(Reservation.Status.CANCELLED_BY_OWNER).id(RESERVATION_ID + 1).build();
        Mockito.when(reservationService.findReservationsWithDuePendingRefundProof(NOW))
                .thenReturn(List.of(due, taken));
        Mockito.when(sweepRowProcessor.claimDueRefundProofReminder(RESERVATION_ID)).thenReturn(true);
        Mockito.when(sweepRowProcessor.claimDueRefundProofReminder(RESERVATION_ID + 1)).thenReturn(false);

        // 2. Act
        final int queued = paymentService.dispatchDueRefundProofReminderEmails();

        // 3. Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testDispatchDueRefundProofReminderEmailsGoesOnAfterAFailingReservation() {
        // 1. Arrange
        final Reservation failing = baseReservation(Reservation.Status.CANCELLED_BY_OWNER).build();
        final Reservation due = baseReservation(Reservation.Status.CANCELLED_BY_OWNER).id(RESERVATION_ID + 1).build();
        Mockito.when(reservationService.findReservationsWithDuePendingRefundProof(NOW))
                .thenReturn(List.of(failing, due));
        Mockito.when(sweepRowProcessor.claimDueRefundProofReminder(RESERVATION_ID))
                .thenThrow(new IllegalStateException("broken row"));
        Mockito.when(sweepRowProcessor.claimDueRefundProofReminder(RESERVATION_ID + 1)).thenReturn(true);

        // 2. Act
        final int queued = paymentService.dispatchDueRefundProofReminderEmails();

        // 3. Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testTheDeadlineSweepReportsWhatItCancelledAndAccepted() {
        // 1. Arrange — the first has no receipt; the second has one its rider never confirmed
        final Reservation unpaid = baseReservation(Reservation.Status.PENDING).build();
        final Reservation paid = baseReservation(Reservation.Status.PENDING).id(RESERVATION_ID + 1).build();
        Mockito.when(reservationService.findPendingPaymentPastDeadline(NOW)).thenReturn(List.of(unpaid, paid));
        Mockito.when(expiredPaymentProofRowCanceller.cancelExpiredReservation(RESERVATION_ID, NOW))
                .thenReturn(Optional.of(unpaid));
        Mockito.when(expiredPaymentProofRowCanceller.cancelExpiredReservation(RESERVATION_ID + 1, NOW))
                .thenReturn(Optional.empty());
        Mockito.when(expiredPaymentProofRowCanceller.acceptExpiredReservationWithReceipt(RESERVATION_ID + 1, NOW))
                .thenReturn(Optional.of(paid));
        RecordingLogProvider.clear();

        // 2. Act
        paymentService.cancelExpiredPendingPaymentReservations();

        // 3. Assert
        Assertions.assertEquals(
                List.of("INFO Payment proof deadline sweep: cancelled 1 and accepted 1 pending reservation(s)"),
                RecordingLogProvider.entries());
    }

    @Test
    void testTheDeadlineSweepGoesOnAfterAReservationThatFails() {
        // 1. Arrange
        final Reservation failing = baseReservation(Reservation.Status.PENDING).build();
        final Reservation unpaid = baseReservation(Reservation.Status.PENDING).id(RESERVATION_ID + 1).build();
        Mockito.when(reservationService.findPendingPaymentPastDeadline(NOW)).thenReturn(List.of(failing, unpaid));
        Mockito.when(expiredPaymentProofRowCanceller.cancelExpiredReservation(RESERVATION_ID, NOW))
                .thenThrow(new IllegalStateException("broken row"));
        Mockito.when(expiredPaymentProofRowCanceller.cancelExpiredReservation(RESERVATION_ID + 1, NOW))
                .thenReturn(Optional.of(unpaid));
        RecordingLogProvider.clear();

        // 2. Act
        paymentService.cancelExpiredPendingPaymentReservations();

        // 3. Assert
        Assertions.assertEquals(
                "INFO Payment proof deadline sweep: cancelled 1 and accepted 0 pending reservation(s)",
                RecordingLogProvider.entries().get(RecordingLogProvider.entries().size() - 1));
    }

    private void givenPendingAndBookable() {
        final Reservation pending = pendingReservation(NOW.plusDays(1));
        Mockito.when(reservationService.getRiderReservationById(RIDER_ID, RESERVATION_ID))
                .thenReturn(Optional.of(pending));
        givenBookable(activeCar());
    }

    /** The rider can be locked and is not blocked, and the car is {@code car}. */
    private void givenBookable(final Car car) {
        Mockito.when(userService.getUserByIdForUpdate(RIDER_ID))
                .thenReturn(Optional.of(User.identities(RIDER_ID, "r@test.com", "R", "Rider")));
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));
    }

    private static Car activeCar() {
        return carWithStatus(Car.Status.ACTIVE);
    }

    private static Car carWithStatus(final Car.Status status) {
        return Car.builder()
                .id(CAR_ID).owner(User.identities(OWNER_ID, "o@test.com", "O", "Owner")).plate("AB123CD")
                .powertrain(Car.Powertrain.GASOLINE).transmission(Car.Transmission.MANUAL).status(status)
                .createdAt(NOW).updatedAt(NOW).build();
    }

    private static Reservation pendingReservation(final OffsetDateTime deadline) {
        return baseReservation(Reservation.Status.PENDING)
                .paymentProofDeadlineAt(deadline)
                .build();
    }

    private static Reservation.Builder baseReservation(final Reservation.Status status) {
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        final Car car = Car.builder()
                .id(CAR_ID).owner(owner).plate("AB123CD")
                .powertrain(Car.Powertrain.GASOLINE).transmission(Car.Transmission.MANUAL)
                .build();
        return Reservation.builder()
                .id(RESERVATION_ID)
                .rider(User.identities(RIDER_ID, "r@test.com", "R", "Rider"))
                .car(car)
                .startDate(OffsetDateTime.parse("2026-04-01T10:00:00Z"))
                .endDate(OffsetDateTime.parse("2026-04-05T18:00:00Z"))
                .status(status)
                .createdAt(OffsetDateTime.parse("2026-03-01T10:00:00Z"))
                .updatedAt(OffsetDateTime.parse("2026-03-01T10:00:00Z"))
                .totalPrice(new BigDecimal("100"));
    }
}
