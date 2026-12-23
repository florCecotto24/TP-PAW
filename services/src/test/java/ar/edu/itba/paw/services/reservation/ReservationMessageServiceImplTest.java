package ar.edu.itba.paw.services.reservation;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException;
import ar.edu.itba.paw.exception.reservation.ReservationMessageException;
import ar.edu.itba.paw.exception.reservation.ReservationNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.reservation.ReservationMessage;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.reservation.ReservationMessageDto;
import ar.edu.itba.paw.models.dto.reservation.ReservationMessageProjection;
import ar.edu.itba.paw.models.util.format.TextTruncationLimits;
import ar.edu.itba.paw.persistence.reservation.ReservationMessageDao;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.policy.ChatAttachmentUploadPolicy;
import ar.edu.itba.paw.policy.ChatAttachmentUploadPolicyImpl;
import ar.edu.itba.paw.policy.ReservationChatPolicy;
import ar.edu.itba.paw.policy.ReservationMessageValidationPolicy;
import ar.edu.itba.paw.util.UploadBinaryMegabyte;

import ar.edu.itba.paw.services.email.EmailService;
import ar.edu.itba.paw.services.file.StoredFileService;
import ar.edu.itba.paw.services.user.UserLocaleService;
import ar.edu.itba.paw.services.user.UserService;
@ExtendWith(MockitoExtension.class)
class ReservationMessageServiceImplTest {

    private static final int DIGEST_BATCH_SIZE = 3;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-01-15T15:00:00Z"), ZoneOffset.UTC);

    private static final long OWNER_ID = 10L;
    private static final long RIDER_ID = 20L;
    private static final long STRANGER_ID = 25L;
    private static final long RESERVATION_ID = 30L;
    private static final long CAR_ID = 40L;
    private static final long STORED_FILE_ID = 99L;

    @Mock
    private ReservationMessageDao reservationMessageDao;

    @Mock
    private ReservationService reservationService;

    @Mock
    private UserService userService;

    @Mock
    private UserLocaleService userLocaleService;

    @Mock
    private MailPublicUrls mailPublicUrls;

    @Mock
    private StoredFileService storedFileService;

    @Mock
    private Environment environment;

    @Mock
    private ReservationLifecycleRowProcessor lifecycleRowProcessor;

    @Mock
    private EmailService emailService;

    private ReservationMessageServiceImpl service;

    @BeforeEach
    void setUp() {
        Mockito.when(environment.getProperty(UploadBinaryMegabyte.PROPERTY_BYTES_PER_BINARY_MB, Integer.class))
                .thenReturn(1048576);
        Mockito.when(environment.getProperty(UploadBinaryMegabyte.PROPERTY_MAX_CHAT_ATTACHMENT_MB, Long.class))
                .thenReturn(25L);
        final ChatAttachmentUploadPolicy chatAttachmentUploadPolicy = new ChatAttachmentUploadPolicyImpl(environment);
        service = new ReservationMessageServiceImpl(
                reservationMessageDao,
                reservationService,
                userService,
                userLocaleService,
                emailService,
                mailPublicUrls,
                storedFileService,
                ReservationMessageValidationPolicy.fromValidatedBodyMaxLength(1000),
                ReservationChatPolicy.fromValidatedConfiguration(7, 50, DIGEST_BATCH_SIZE),
                chatAttachmentUploadPolicy,
                lifecycleRowProcessor,
                CLOCK);
    }

    private static Car car() {
        return Car.builder()
                .id(CAR_ID).owner(User.identities(OWNER_ID, "o@test.com", "O", "Owner")).plate("AB123CD")
                .powertrain(Car.Powertrain.GASOLINE).transmission(Car.Transmission.MANUAL)
                .build();
    }

    private static Reservation reservation(final Reservation.Status status) {
        final Car carRef = car();
        final OffsetDateTime now = OffsetDateTime.now(CLOCK);
        return Reservation.builder()
                .id(RESERVATION_ID)
                .rider(User.identities(RIDER_ID, "r@test.com", "R", "Rider"))
                .car(carRef)
                .startDate(now.minusDays(1))
                .endDate(now.plusDays(2))
                .status(status)
                .createdAt(now.minusDays(5))
                .updatedAt(now)
                .totalPrice(new BigDecimal("100"))
                .build();
    }

    /** An accepted reservation, whose chat is open for its rider and its owner. */
    private void stubParticipant() {
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(reservation(Reservation.Status.ACCEPTED)));
    }

    private static User riderUser() {
        return User.identities(RIDER_ID, "r@test.com", "R", "Rider");
    }

    @Test
    void testIsChatAvailableWhenAccepted() {
        // 1.Arrange
        final Reservation res = reservation(Reservation.Status.ACCEPTED);

        // 2.Act / 3.Assert
        Assertions.assertTrue(service.isChatAvailable(res));
    }

    @Test
    void testIsChatAvailableWhenPending() {
        // 1.Arrange
        final Reservation res = reservation(Reservation.Status.PENDING);

        // 2.Act / 3.Assert
        Assertions.assertFalse(service.isChatAvailable(res));
    }

    @Test
    void testIsChatAvailableWhenFinishedBeyondGracePeriod() {
        // 1.Arrange
        final OffsetDateTime now = OffsetDateTime.now(CLOCK);
        final Car carRef = car();
        final Reservation res = Reservation.builder()
                .id(RESERVATION_ID)
                .rider(User.identities(RIDER_ID, "r@test.com", "R", "Rider"))
                .car(carRef)
                .startDate(now.minusDays(20))
                .endDate(now.minusDays(10))
                .status(Reservation.Status.FINISHED)
                .createdAt(now.minusDays(25))
                .updatedAt(now)
                .totalPrice(new BigDecimal("100"))
                .build();

        // 2.Act / 3.Assert
        Assertions.assertFalse(service.isChatAvailable(res));
    }

    @Test
    void testGetMessagesForParticipantReturnsFirstPageMetadata() {
        // 1.Arrange
        stubParticipant();
        Mockito.when(reservationMessageDao.countByReservationId(RESERVATION_ID)).thenReturn(120L);
        Mockito.when(reservationMessageDao.findProjectedByReservationIdOrderByCreatedAtAsc(RESERVATION_ID, 0, 50))
                .thenReturn(List.of());

        // 2.Act
        final Page<ReservationMessageDto> firstPage =
                service.getMessagesForParticipant(RIDER_ID, RESERVATION_ID, 0, 50);

        // 3.Assert
        Assertions.assertEquals(120L, firstPage.getTotalItems());
        Assertions.assertEquals(0, firstPage.getCurrentPage());
        Assertions.assertEquals(50, firstPage.getPageSize());
        Assertions.assertTrue(firstPage.isHasNext());
        Assertions.assertFalse(firstPage.isHasPrevious());
    }

    @Test
    void testTheOwnerOfTheCarReadsTheChat() {
        // 1.Arrange
        stubParticipant();
        Mockito.when(reservationMessageDao.findProjectedByReservationIdOrderByCreatedAtAsc(RESERVATION_ID, 0, 50))
                .thenReturn(List.of());
        Mockito.when(reservationMessageDao.countByReservationId(RESERVATION_ID)).thenReturn(4L);

        // 2.Act
        final Page<ReservationMessageDto> page = service.getMessagesForParticipant(OWNER_ID, RESERVATION_ID, 0, 50);

        // 3.Assert
        Assertions.assertEquals(4L, page.getTotalItems());
    }

    @Test
    void testAStrangerCannotReadTheChat() {
        // 1.Arrange
        stubParticipant();

        // 2.Act / 3.Assert
        final ReservationAccessDeniedException ex = Assertions.assertThrows(
                ReservationAccessDeniedException.class,
                () -> service.getMessagesForParticipant(STRANGER_ID, RESERVATION_ID, 0, 50));
        Assertions.assertEquals(MessageKeys.RESERVATION_CHAT_NOT_PARTICIPANT, ex.getMessageCode());
    }

    @Test
    void testTheChatOfAMissingReservationIsNotFound() {
        // 1.Arrange
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        final ReservationNotFoundException ex = Assertions.assertThrows(
                ReservationNotFoundException.class,
                () -> service.getMessagesForParticipant(RIDER_ID, RESERVATION_ID, 0, 50));
        Assertions.assertEquals(MessageKeys.RESERVATION_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    void testGetMessagesForParticipantIsEmptyPastTheLastPage() {
        // 1.Arrange
        stubParticipant();
        Mockito.when(reservationMessageDao.countByReservationId(RESERVATION_ID)).thenReturn(120L);
        Mockito.when(reservationMessageDao.findProjectedByReservationIdOrderByCreatedAtAsc(RESERVATION_ID, 9, 50))
                .thenReturn(List.of());

        // 2.Act
        final Page<ReservationMessageDto> pastTheEnd =
                service.getMessagesForParticipant(RIDER_ID, RESERVATION_ID, 9, 50);

        // 3.Assert
        Assertions.assertEquals(9, pastTheEnd.getCurrentPage());
        Assertions.assertTrue(pastTheEnd.getContent().isEmpty());
    }

    @Test
    void testGetAdminChatMessagesTellsWhoSentEachMessage() {
        // 1.Arrange
        final ReservationMessageProjection fromRider = new ReservationMessageProjection(
                1L, RESERVATION_ID, RIDER_ID,
                "Hello", OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), false,
                null, null, null, null);
        Mockito.when(reservationService.findReservationReusingLoaded(RESERVATION_ID))
                .thenReturn(Optional.of(reservation(Reservation.Status.ACCEPTED)));
        Mockito.when(reservationMessageDao.findProjectedByReservationIdOrderByCreatedAtAsc(RESERVATION_ID, 0, 50))
                .thenReturn(List.of(fromRider));

        // 2.Act
        final List<ReservationMessageDto> messages = service.getAdminChatMessages(RESERVATION_ID, 0, 50);

        // 3.Assert
        Assertions.assertEquals(RIDER_ID, messages.get(0).getSenderUserId());
    }

    @Test
    void testPostMessageRejectsEmptyBody() {
        // 1.Arrange: the SUT validates the body first and short-circuits before any DAO/service
        // call — no need to stub the participant lookup here.

        // 2.Act & 3.Assert
        final ReservationMessageException ex = Assertions.assertThrows(
                ReservationMessageException.class,
                () -> service.postMessage(RIDER_ID, RESERVATION_ID, "   "));
        Assertions.assertEquals(MessageKeys.RESERVATION_CHAT_BODY_EMPTY, ex.getMessageCode());
    }

    @Test
    void testPostMessageWithAttachmentRejectsEmptyBodyAndNoFile() {
        // 1.Arrange

        // 2.Act & 3.Assert
        final ReservationMessageException ex = Assertions.assertThrows(
                ReservationMessageException.class,
                () -> service.postMessageWithAttachment(RIDER_ID, RESERVATION_ID, "  ", null, null, null));
        Assertions.assertEquals(MessageKeys.RESERVATION_CHAT_ATTACHMENT_REQUIRED, ex.getMessageCode());
    }

    @Test
    void testPostMessageWithAttachmentRejectsAnEmptyFileEvenWithText() {
        // 1.Arrange

        // 2.Act & 3.Assert
        final ReservationMessageException ex = Assertions.assertThrows(
                ReservationMessageException.class,
                () -> service.postMessageWithAttachment(
                        RIDER_ID, RESERVATION_ID, "See attached", "a.pdf", "application/pdf", new byte[0]));
        Assertions.assertEquals(MessageKeys.RESERVATION_CHAT_ATTACHMENT_EMPTY, ex.getMessageCode());
    }

    @Test
    void testPostMessageWithAttachmentRejectsInvalidType() {
        // 1.Arrange

        // 2.Act & 3.Assert
        final ReservationMessageException ex = Assertions.assertThrows(
                ReservationMessageException.class,
                () -> service.postMessageWithAttachment(
                        RIDER_ID, RESERVATION_ID, "", "virus.exe", "application/x-msdownload", new byte[] {1}));
        Assertions.assertEquals(MessageKeys.RESERVATION_CHAT_ATTACHMENT_INVALID, ex.getMessageCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {".exe.txt", ".exe-.txt."})
    void testPostMessageWithAttachmentKeepsTheExtensionOfALongName(final String ending) {
        // 1.Arrange
        stubParticipant();
        final String stem = "a".repeat(TextTruncationLimits.RESERVATION_ATTACHMENT_FILENAME - 4);
        final byte[] bytes = new byte[] {1};
        final StoredFile storedFile = StoredFile.identified(
                STORED_FILE_ID,
                User.identities(RIDER_ID, "r@test.com", "R", "Rider"),
                stem + ".txt",
                "text/plain",
                bytes,
                OffsetDateTime.now(CLOCK));
        Mockito.when(storedFileService.create(RIDER_ID, stem + ".txt", "text/plain", bytes))
                .thenReturn(storedFile);
        final ReservationMessage saved = Mockito.mock(ReservationMessage.class);
        Mockito.when(saved.getId()).thenReturn(7L);
        Mockito.when(saved.getReservationId()).thenReturn(RESERVATION_ID);
        Mockito.when(saved.getSender()).thenReturn(riderUser());
        Mockito.when(saved.getBody()).thenReturn("");
        Mockito.when(saved.getCreatedAt()).thenReturn(OffsetDateTime.now(CLOCK));
        Mockito.when(saved.getAttachment()).thenReturn(storedFile);
        Mockito.when(reservationMessageDao.create(RESERVATION_ID, RIDER_ID, "", STORED_FILE_ID))
                .thenReturn(saved);

        // 2.Act
        final ReservationMessageDto dto = service.postMessageWithAttachment(
                RIDER_ID, RESERVATION_ID, "", stem + ending, "text/plain", bytes);

        // 3.Assert
        Assertions.assertEquals(stem + ".txt", dto.getAttachment().getFileName());
    }

    @Test
    void testPostMessageWithAttachmentRejectsOversizedFile() {
        // 1.Arrange
        final byte[] tooLarge = new byte[26 * 1024 * 1024];

        // 2.Act & 3.Assert
        final ReservationMessageException ex = Assertions.assertThrows(
                ReservationMessageException.class,
                () -> service.postMessageWithAttachment(
                        RIDER_ID, RESERVATION_ID, "", "big.pdf", "application/pdf", tooLarge));
        Assertions.assertEquals(MessageKeys.RESERVATION_CHAT_ATTACHMENT_TOO_LARGE, ex.getMessageCode());
    }

    @Test
    void testPostMessageWithAttachmentPersistsMessageWithFile() {
        // 1.Arrange
        stubParticipant();
        final byte[] pdfBytes = new byte[] {0x25, 0x50, 0x44, 0x46, 0x2d}; // %PDF-
        final StoredFile storedFile = StoredFile.identified(
                STORED_FILE_ID,
                User.identities(RIDER_ID, "r@test.com", "R", "Rider"),
                "receipt.pdf",
                "application/pdf",
                pdfBytes,
                OffsetDateTime.now(CLOCK));
        Mockito.when(storedFileService.create(RIDER_ID, "receipt.pdf", "application/pdf", pdfBytes))
                .thenReturn(storedFile);
        final ReservationMessage saved = Mockito.mock(ReservationMessage.class);
        Mockito.when(saved.getId()).thenReturn(7L);
        Mockito.when(saved.getReservationId()).thenReturn(RESERVATION_ID);
        Mockito.when(saved.getSender()).thenReturn(riderUser());
        Mockito.when(saved.getBody()).thenReturn("See attached");
        Mockito.when(saved.getCreatedAt()).thenReturn(OffsetDateTime.now(CLOCK));
        Mockito.when(saved.getAttachment()).thenReturn(storedFile);
        Mockito.when(reservationMessageDao.create(RESERVATION_ID, RIDER_ID, "See attached", STORED_FILE_ID))
                .thenReturn(saved);

        // 2.Act
        final ReservationMessageDto dto = service.postMessageWithAttachment(
                RIDER_ID, RESERVATION_ID, "See attached", "receipt.pdf", "application/pdf", pdfBytes);

        // 3.Assert
        Assertions.assertEquals(7L, dto.getId());
        Assertions.assertNotNull(dto.getAttachment());
        Assertions.assertEquals("receipt.pdf", dto.getAttachment().getFileName());
        Assertions.assertEquals(5L, dto.getAttachment().getSizeBytes());
        Assertions.assertEquals("PDF", dto.getAttachment().getKind().name());
    }

    @Test
    void testPostMessageWithAttachmentAllowsEmptyBodyWhenFilePresent() {
        // 1.Arrange
        stubParticipant();
        final byte[] pngBytes = new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
        final StoredFile storedFile = StoredFile.identified(
                STORED_FILE_ID,
                User.identities(RIDER_ID, "r@test.com", "R", "Rider"),
                "shot.png",
                "image/png",
                pngBytes,
                OffsetDateTime.now(CLOCK));
        Mockito.when(storedFileService.create(RIDER_ID, "shot.png", "image/png", pngBytes))
                .thenReturn(storedFile);
        final ReservationMessage saved = Mockito.mock(ReservationMessage.class);
        Mockito.when(saved.getId()).thenReturn(8L);
        Mockito.when(saved.getReservationId()).thenReturn(RESERVATION_ID);
        Mockito.when(saved.getSender()).thenReturn(riderUser());
        Mockito.when(saved.getBody()).thenReturn("");
        Mockito.when(saved.getCreatedAt()).thenReturn(OffsetDateTime.now(CLOCK));
        Mockito.when(saved.getAttachment()).thenReturn(storedFile);
        Mockito.when(reservationMessageDao.create(RESERVATION_ID, RIDER_ID, "", STORED_FILE_ID))
                .thenReturn(saved);

        // 2.Act
        final ReservationMessageDto dto =
                service.postMessageWithAttachment(RIDER_ID, RESERVATION_ID, "", "shot.png", "image/png", pngBytes);

        // 3.Assert
        Assertions.assertEquals("", dto.getBody());
        Assertions.assertNotNull(dto.getAttachment());
        Assertions.assertEquals("IMAGE", dto.getAttachment().getKind().name());
    }

    @Test
    void testPostMessageReturnsPersistedMessageDto() {
        // 1.Arrange
        stubParticipant();
        final ReservationMessage saved = Mockito.mock(ReservationMessage.class);
        Mockito.when(saved.getId()).thenReturn(1L);
        Mockito.when(saved.getReservationId()).thenReturn(RESERVATION_ID);
        Mockito.when(saved.getSender()).thenReturn(riderUser());
        Mockito.when(saved.getBody()).thenReturn("Hello");
        Mockito.when(saved.getCreatedAt()).thenReturn(OffsetDateTime.now(CLOCK));
        Mockito.when(saved.getAttachment()).thenReturn(null);
        Mockito.when(reservationMessageDao.create(RESERVATION_ID, RIDER_ID, "Hello")).thenReturn(saved);

        // 2.Act
        final ReservationMessageDto dto = service.postMessage(RIDER_ID, RESERVATION_ID, "Hello");

        // 3.Assert
        Assertions.assertEquals(1L, dto.getId());
        Assertions.assertEquals("Hello", dto.getBody());
        Assertions.assertNull(dto.getAttachment());
    }

    @Test
    void testDispatchChatDigestEmailsReturnsZeroWhenNoPendingMessages() {
        // 1.Arrange
        Mockito.when(reservationMessageDao.findPendingEmailNotificationAfter(null, DIGEST_BATCH_SIZE)).thenReturn(List.of());

        // 2.Act
        final int queued = service.dispatchChatDigestEmails();

        // 3.Assert
        Assertions.assertEquals(0, queued);
    }

    @Test
    void testDispatchChatDigestEmailsSkipsSeenMessages() {
        // 1.Arrange: the SUT short-circuits on isSeen() == true before touching any other field,
        // so we only stub that read here (no reservation / sender / id needed).
        final ReservationMessage message = Mockito.mock(ReservationMessage.class);
        Mockito.when(message.isSeen()).thenReturn(true);

        Mockito.when(reservationMessageDao.findPendingEmailNotificationAfter(null, DIGEST_BATCH_SIZE)).thenReturn(List.of(message));

        // 2.Act
        final int queued = service.dispatchChatDigestEmails();

        // 3.Assert
        Assertions.assertEquals(0, queued);
    }

    @Test
    void testDispatchChatDigestEmailsSendsOneDigestForRecipient() {
        // 1.Arrange
        final Reservation reservation = reservation(Reservation.Status.ACCEPTED);
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        final User rider = User.identities(RIDER_ID, "r@test.com", "R", "Rider");

        final ReservationMessage message = Mockito.mock(ReservationMessage.class);
        Mockito.when(message.getId()).thenReturn(55L);
        Mockito.when(message.getReservation()).thenReturn(reservation);
        Mockito.when(message.getReservationId()).thenReturn(RESERVATION_ID);
        Mockito.when(message.getSenderUserId()).thenReturn(RIDER_ID);
        Mockito.when(message.getSender()).thenReturn(rider);
        Mockito.when(message.getBody()).thenReturn("When can I pick up?");
        Mockito.when(message.getCreatedAt()).thenReturn(OffsetDateTime.now(CLOCK));
        Mockito.when(message.isSeen()).thenReturn(false);

        Mockito.when(reservationMessageDao.findPendingEmailNotificationAfter(null, DIGEST_BATCH_SIZE)).thenReturn(List.of(message));
        Mockito.when(lifecycleRowProcessor.markChatDigestNotified(List.of(55L))).thenReturn(true);
        Mockito.when(userService.getUsersByIds(Set.of(OWNER_ID))).thenReturn(List.of(owner));
        Mockito.when(userLocaleService.resolveMailLocaleFor(owner)).thenReturn(Locale.ENGLISH);
        Mockito.when(mailPublicUrls.absolutePath("/my-reservations/30?chat=open"))
                .thenReturn("https://example.com/my-reservations/30?chat=open");

        // 2.Act
        final int queued = service.dispatchChatDigestEmails();

        // 3.Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testDispatchChatDigestEmailsProcessesTheBatchAfterAFullOne() {
        // 1.Arrange: a full first page (already seen) and one pending message on the second
        final ReservationMessage seen = Mockito.mock(ReservationMessage.class);
        Mockito.when(seen.isSeen()).thenReturn(true);
        Mockito.when(seen.getId()).thenReturn(200L);
        Mockito.when(reservationMessageDao.findPendingEmailNotificationAfter(null, DIGEST_BATCH_SIZE))
                .thenReturn(Collections.nCopies(DIGEST_BATCH_SIZE, seen));
        Mockito.when(userService.getUsersByIds(Set.of())).thenReturn(List.of());
        stubLastPageWithOneDigest(200L);

        // 2.Act
        final int queued = service.dispatchChatDigestEmails();

        // 3.Assert
        Assertions.assertEquals(1, queued);
    }

    @Test
    void testDispatchChatDigestEmailsMovesPastABatchWhoseClaimFails() {
        // 1.Arrange: the rider's messages cannot be claimed, so they stay pending
        final Reservation reservation = reservation(Reservation.Status.ACCEPTED);
        final ReservationMessage failing = Mockito.mock(ReservationMessage.class);
        Mockito.when(failing.getId()).thenReturn(200L);
        Mockito.when(failing.getReservation()).thenReturn(reservation);
        Mockito.when(failing.getSenderUserId()).thenReturn(OWNER_ID);
        Mockito.when(reservationMessageDao.findPendingEmailNotificationAfter(null, DIGEST_BATCH_SIZE))
                .thenReturn(Collections.nCopies(DIGEST_BATCH_SIZE, failing));
        Mockito.when(lifecycleRowProcessor.markChatDigestNotified(Collections.nCopies(DIGEST_BATCH_SIZE, 200L)))
                .thenThrow(new IllegalStateException("lock timeout"));
        Mockito.when(userService.getUsersByIds(Set.of(RIDER_ID))).thenReturn(List.of(riderUser()));
        stubLastPageWithOneDigest(200L);

        // 2.Act
        final int queued = service.dispatchChatDigestEmails();

        // 3.Assert
        Assertions.assertEquals(1, queued);
    }

    /** The page after {@code afterId} holds one message of the rider to the owner, ready to be sent. */
    private void stubLastPageWithOneDigest(final long afterId) {
        final Reservation reservation = reservation(Reservation.Status.ACCEPTED);
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        final ReservationMessage message = Mockito.mock(ReservationMessage.class);
        Mockito.when(message.getId()).thenReturn(201L);
        Mockito.when(message.getReservation()).thenReturn(reservation);
        Mockito.when(message.getReservationId()).thenReturn(RESERVATION_ID);
        Mockito.when(message.getSenderUserId()).thenReturn(RIDER_ID);
        Mockito.when(message.getSender()).thenReturn(riderUser());
        Mockito.when(message.getBody()).thenReturn("When can I pick up?");
        Mockito.when(message.getCreatedAt()).thenReturn(OffsetDateTime.parse("2026-04-01T10:00:00Z"));
        Mockito.when(reservationMessageDao.findPendingEmailNotificationAfter(afterId, DIGEST_BATCH_SIZE)).thenReturn(List.of(message));
        Mockito.when(lifecycleRowProcessor.markChatDigestNotified(List.of(201L))).thenReturn(true);
        Mockito.when(userService.getUsersByIds(Set.of(OWNER_ID))).thenReturn(List.of(owner));
        Mockito.when(userLocaleService.resolveMailLocaleFor(owner)).thenReturn(Locale.ENGLISH);
        Mockito.when(mailPublicUrls.absolutePath("/my-reservations/30?chat=open"))
                .thenReturn("https://example.com/my-reservations/30?chat=open");
    }
}
