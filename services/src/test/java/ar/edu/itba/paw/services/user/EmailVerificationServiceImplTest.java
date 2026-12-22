package ar.edu.itba.paw.services.user;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.exception.user.VerificationCodeInvalidException;
import ar.edu.itba.paw.models.domain.user.EmailVerificationCode;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.util.rules.SupportedLocales;
import ar.edu.itba.paw.models.util.security.OtpCodeDigest;
import ar.edu.itba.paw.policy.VerificationCodePolicy;

import ar.edu.itba.paw.services.support.InMemoryEmailVerificationCodeDao;
import ar.edu.itba.paw.services.support.RecordingEmailService;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceImplTest {

    private static final long USER_ID = 11L;
    private static final int MAX_ATTEMPTS = 8;
    private static final int OVERLAPPING_ATTEMPTS = 40;
    private static final String EMAIL = "user@example.com";
    private static final String SALT = "0123456789abcdef0123456789abcdef";
    private static final String OTHER_SALT = "fedcba9876543210fedcba9876543210";

    private final OtpCodeDigest otpCodeDigest =
            new OtpCodeDigest("unit-test-otp-pepper-at-least-32-bytes".getBytes(StandardCharsets.UTF_8));

    // In-memory fake: the persisted digest row is the observable — tests read
    // it back through the fake's stored state instead of capturing interactions with a mock DAO.
    private InMemoryEmailVerificationCodeDao dao;
    private RecordingEmailService emailService;

    @Mock
    private UserService userService;

    @Mock
    private UserLocaleService userLocaleService;

    private EmailVerificationServiceImpl service;

    @BeforeEach
    void setUp() {
        dao = new InMemoryEmailVerificationCodeDao();
        emailService = RecordingEmailService.create();
        service = serviceOver(dao);
    }

    private EmailVerificationServiceImpl serviceOver(final InMemoryEmailVerificationCodeDao codes) {
        final OtpAttemptLimiter limiter = InMemoryOtpAttempts.limiter(MAX_ATTEMPTS, Duration.ofMinutes(15));
        return new EmailVerificationServiceImpl(
                codes, emailService, userService, userLocaleService,
                VerificationCodePolicy.fromValidatedConfiguration(6, 5),
                limiter,
                otpCodeDigest,
                new EmailVerificationCodeConsumer(codes, userService, limiter, otpCodeDigest, Clock.systemUTC()),
                Clock.systemUTC());
    }

    @Test
    void testIssueFreshVerificationCodePersistsOnlyTheDigestOfTheMailedCode() {
        // 1.Arrange
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, SupportedLocales.DEFAULT))
                .thenReturn(new Locale("es"));

        // 2.Act
        service.issueFreshVerificationCode(USER_ID, EMAIL, null);

        // 3.Assert
        final String mailed = emailService.mailedVerificationCodes().get(0);
        final EmailVerificationCode stored = dao.storedRowFor(USER_ID).orElseThrow();
        Assertions.assertTrue(mailed.matches("\\d{6}"), "the mailed code must be six decimal digits");
        Assertions.assertNotEquals(mailed, stored.getCode());
        Assertions.assertEquals(otpCodeDigest.digest(stored.getSalt(), mailed), stored.getCode());
    }

    @Test
    void testRequestVerificationCodeMailsNothingForADeletedAccount() {
        // 1.Arrange — unverified, so only the deletion keeps a code (and its mail) from being issued.
        final User deleted = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .forename("Ada")
                .surname("Lovelace")
                .emailValidated(false)
                .build();
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(deleted));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(deleted));

        // 2.Act
        service.requestVerificationCode(EMAIL, new Locale("es"));

        // 3.Assert
        Assertions.assertTrue(emailService.mailedVerificationCodes().isEmpty());
    }

    @Test
    void testRequestVerificationCodeStoresNoCodeForADeletedAccount() {
        // 1.Arrange
        final User deleted = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .forename("Ada")
                .surname("Lovelace")
                .emailValidated(false)
                .build();
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(deleted));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(deleted));

        // 2.Act
        service.requestVerificationCode(EMAIL, new Locale("es"));

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty());
    }

    @Test
    void testRequestVerificationCodeForAnUnknownAddressMailsNothing() {
        // 1.Arrange
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.empty());

        // 2.Act
        service.requestVerificationCode(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(emailService.mailedVerificationCodes().isEmpty());
    }

    @Test
    void testRequestVerificationCodeStoresACodeForAPendingAccount() {
        // 1.Arrange
        final User pending = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .forename("Ada")
                .surname("Lovelace")
                .emailValidated(false)
                .build();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(pending));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(pending));
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH))
                .thenReturn(Locale.ENGLISH);

        // 2.Act
        service.requestVerificationCode(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isPresent());
    }

    @Test
    void testRequestVerificationCodeStoresNoCodeForAVerifiedAccount() {
        // 1.Arrange
        final User verified = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .forename("Ada")
                .surname("Lovelace")
                .emailValidated(true)
                .build();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(verified));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(verified));

        // 2.Act
        service.requestVerificationCode(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty());
    }

    @Test
    void testIssueFreshVerificationCodeReplacesPreviouslyStoredCode() {
        // 1.Arrange
        dao.seedCode(USER_ID, SALT, "STALE-SENTINEL", Instant.now().plus(Duration.ofMinutes(5)));
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH))
                .thenReturn(Locale.ENGLISH);

        // 2.Act
        service.issueFreshVerificationCode(USER_ID, EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).orElseThrow().matches("[0-9a-f]{64}"),
                "a fresh digest must replace the previously stored one");
    }

    @Test
    void testRequestVerificationCodeKeepsAnActiveCode() {
        // 1.Arrange
        final User pending = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .forename("Ada")
                .surname("Lovelace")
                .emailValidated(false)
                .build();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(pending));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(pending));
        final String existingDigest = otpCodeDigest.digest(SALT, "111111");
        dao.seedCode(USER_ID, SALT, existingDigest, Instant.now().plus(Duration.ofMinutes(5)));

        // 2.Act
        service.requestVerificationCode(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertEquals(Optional.of(existingDigest), dao.storedCodeFor(USER_ID),
                "the already active code must be kept untouched");
    }

    @Test
    void testRequestVerificationCodeReplacesAnExpiredCode() {
        // 1.Arrange
        final User pending = User.builder()
                .id(USER_ID)
                .email(EMAIL)
                .forename("Ada")
                .surname("Lovelace")
                .emailValidated(false)
                .build();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(pending));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(pending));
        dao.seedCode(USER_ID, SALT, "EXPIRED-SENTINEL", Instant.now().minusSeconds(60));
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH))
                .thenReturn(Locale.ENGLISH);

        // 2.Act
        service.requestVerificationCode(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).orElseThrow().matches("[0-9a-f]{64}"),
                "the expired row must be replaced by a fresh digest");
    }

    @Test
    void testVerifyEmailAndConsumeCodeThrowsWhenUserMissing() {
        // 1.Arrange
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        final UserNotFoundException ex = Assertions.assertThrows(UserNotFoundException.class,
                () -> service.verifyEmailAndConsumeCode(EMAIL, "123456"));

        Assertions.assertEquals(MessageKeys.USER_ACCOUNT_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    void testVerifyEmailAndConsumeCodeThrowsWhenCodeInvalid() {
        // 1.Arrange
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().plus(Duration.ofMinutes(5)));

        // 2.Act / 3.Assert
        final VerificationCodeInvalidException ex = Assertions.assertThrows(
                VerificationCodeInvalidException.class,
                () -> service.verifyEmailAndConsumeCode(EMAIL, "000000"));

        Assertions.assertEquals(MessageKeys.USER_VERIFICATION_CODE_INVALID, ex.getMessageCode());
    }

    @Test
    void testVerifyEmailAndConsumeCodeThrowsWhenCodeExpired() {
        // 1.Arrange
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().minusSeconds(60));

        // 2.Act / 3.Assert
        final VerificationCodeInvalidException ex = Assertions.assertThrows(
                VerificationCodeInvalidException.class,
                () -> service.verifyEmailAndConsumeCode(EMAIL, "123456"));

        Assertions.assertEquals(MessageKeys.USER_VERIFICATION_CODE_INVALID, ex.getMessageCode());
    }

    @Test
    void testVerifyEmailAndConsumeCodeReturnsUserIdOnSuccess() {
        // 1.Arrange
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().plus(Duration.ofMinutes(5)));

        // 2.Act
        final long returnedId = service.verifyEmailAndConsumeCode(EMAIL, "123456");

        // 3.Assert
        Assertions.assertEquals(USER_ID, returnedId);
    }

    @Test
    void testVerifyEmailAndConsumeCodeConsumesStoredCode() {
        // 1.Arrange
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().plus(Duration.ofMinutes(5)));

        // 2.Act
        service.verifyEmailAndConsumeCode(EMAIL, "123456");

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty(),
                "the code must be consumed (deleted) after a successful verification");
    }

    @Test
    void testVerifyEmailAndConsumeCodeKeepsTheCodeWhenTheAccountWasDeletedWhileWaiting() {
        // 1.Arrange
        final User found = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        final User deleted = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(found));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(deleted));
        final String digest = otpCodeDigest.digest(SALT, "123456");
        dao.seedCode(USER_ID, SALT, digest, Instant.now().plus(Duration.ofMinutes(5)));

        // 2.Act
        final UserNotFoundException ex = Assertions.assertThrows(UserNotFoundException.class,
                () -> service.verifyEmailAndConsumeCode(EMAIL, "123456"));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_ACCOUNT_NOT_FOUND, ex.getMessageCode());
        Assertions.assertEquals(Optional.of(digest), dao.storedCodeFor(USER_ID),
                "the account must be checked under the lock, before the code is consumed");
    }

    @Test
    void testVerifyEmailAndConsumeCodeRejectsTheRightCodeAfterTheLastAttempt() {
        // 1.Arrange
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        final String digest = otpCodeDigest.digest(SALT, "123456");
        dao.seedCode(USER_ID, SALT, digest, Instant.now().plus(Duration.ofMinutes(5)));
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            Assertions.assertThrows(VerificationCodeInvalidException.class,
                    () -> service.verifyEmailAndConsumeCode(EMAIL, "000000"));
        }

        // 2.Act
        Assertions.assertThrows(OtpAttemptsExceededException.class,
                () -> service.verifyEmailAndConsumeCode(EMAIL, "123456"));

        // 3.Assert
        Assertions.assertEquals(Optional.of(digest), dao.storedCodeFor(USER_ID));
    }

    @Test
    void testVerifyEmailAndConsumeCodeRejectsEveryAttemptPastTheLimitWhenTheyOverlap() {
        // 1.Arrange — every check of the code starts the next attempt before it ends; only the last one is right.
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        final AtomicInteger sent = new AtomicInteger();
        final AtomicInteger rejected = new AtomicInteger();
        final InMemoryEmailVerificationCodeDao overlapping = new InMemoryEmailVerificationCodeDao() {
            @Override
            public List<EmailVerificationCode> findActiveCodes(final long userId, final Instant now) {
                sendNextCode(sent, rejected);
                return super.findActiveCodes(userId, now);
            }
        };
        overlapping.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().plus(Duration.ofMinutes(5)));
        service = serviceOver(overlapping);

        // 2.Act
        while (sent.get() < OVERLAPPING_ATTEMPTS) {
            sendNextCode(sent, rejected);
        }

        // 3.Assert
        Assertions.assertEquals(OVERLAPPING_ATTEMPTS - MAX_ATTEMPTS, rejected.get());
    }

    @Test
    void testVerifyEmailAndConsumeCodeCountsNothingWithoutAnActiveCode() {
        // 1.Arrange
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        for (int i = 0; i <= MAX_ATTEMPTS; i++) {
            Assertions.assertThrows(VerificationCodeInvalidException.class,
                    () -> service.verifyEmailAndConsumeCode(EMAIL, "000000"));
        }
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().plus(Duration.ofMinutes(5)));

        // 2.Act
        final long verifiedId = service.verifyEmailAndConsumeCode(EMAIL, "123456");

        // 3.Assert
        Assertions.assertEquals(USER_ID, verifiedId);
    }

    private void sendNextCode(final AtomicInteger sent, final AtomicInteger rejected) {
        final int attempt = sent.incrementAndGet();
        if (attempt > OVERLAPPING_ATTEMPTS) {
            return;
        }
        try {
            service.verifyEmailAndConsumeCode(EMAIL, attempt == OVERLAPPING_ATTEMPTS ? "123456" : "000000");
        } catch (final VerificationCodeInvalidException wrongCode) {
            Assertions.assertEquals(MessageKeys.USER_VERIFICATION_CODE_INVALID, wrongCode.getMessageCode());
        } catch (final OtpAttemptsExceededException pastTheLimit) {
            rejected.incrementAndGet();
        }
    }

    @Test
    void testVerifyEmailAndConsumeCodeRejectsTheRightCodeUnderAnotherSalt() {
        // 1.Arrange
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, OTHER_SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().plus(Duration.ofMinutes(5)));

        // 2.Act / 3.Assert
        Assertions.assertThrows(
                VerificationCodeInvalidException.class,
                () -> service.verifyEmailAndConsumeCode(EMAIL, "123456"));
    }

    @Test
    void testVerifyEmailAndConsumeCodeAcceptsTheMailedCode() {
        // 1.Arrange
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH))
                .thenReturn(Locale.ENGLISH);
        service.issueFreshVerificationCode(USER_ID, EMAIL, Locale.ENGLISH);
        final String mailed = emailService.mailedVerificationCodes().get(0);

        // 2.Act
        final long returnedId = service.verifyEmailAndConsumeCode(EMAIL, mailed);

        // 3.Assert
        Assertions.assertEquals(USER_ID, returnedId);
    }

    @Test
    void testMatchesVerificationCodeAcceptsTheMailedCode() {
        // 1.Arrange
        pendingAccountWithCode("123456");

        // 2.Act
        final boolean matches = service.matchesVerificationCode(EMAIL, "123456");

        // 3.Assert
        Assertions.assertTrue(matches);
    }

    @Test
    void testMatchesVerificationCodeKeepsTheCode() {
        // 1.Arrange — the PATCH that verifies uses it up, not the sign-in that names the account
        pendingAccountWithCode("123456");

        // 2.Act
        service.matchesVerificationCode(EMAIL, "123456");

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isPresent());
    }

    @Test
    void testMatchesVerificationCodeRejectsAWrongCode() {
        // 1.Arrange
        pendingAccountWithCode("123456");

        // 2.Act
        final boolean matches = service.matchesVerificationCode(EMAIL, "000000");

        // 3.Assert
        Assertions.assertFalse(matches);
    }

    @Test
    void testMatchesVerificationCodeRejectsTheCodeOfAVerifiedAccount() {
        // 1.Arrange
        final User verified = User.builder().id(USER_ID).email(EMAIL).forename("Ada").surname("Lovelace")
                .emailValidated(true).build();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(verified));

        // 2.Act
        final boolean matches = service.matchesVerificationCode(EMAIL, "123456");

        // 3.Assert
        Assertions.assertFalse(matches);
    }

    @Test
    void testMatchesVerificationCodeRejectsTheRightCodeAfterTheLastAttempt() {
        // 1.Arrange
        pendingAccountWithCode("123456");
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            service.matchesVerificationCode(EMAIL, "000000");
        }

        // 2.Act / 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class,
                () -> service.matchesVerificationCode(EMAIL, "123456"));
    }

    private void pendingAccountWithCode(final String code) {
        final User user = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, code), Instant.now().plus(Duration.ofMinutes(5)));
    }

    @Test
    void testPurgeExpiredCodesDeletesTheExpiredCode() {
        // 1.Arrange
        final Instant now = Instant.parse("2026-06-01T12:00:00Z");
        dao.seedCode(1L, SALT, otpCodeDigest.digest(SALT, "111111"), now.minus(Duration.ofMinutes(1)));

        // 2.Act
        service.purgeExpiredCodes(now);

        // 3.Assert
        Assertions.assertTrue(dao.storedRowFor(1L).isEmpty());
    }

    @Test
    void testPurgeExpiredCodesKeepsAnActiveCode() {
        // 1.Arrange
        final Instant now = Instant.parse("2026-06-01T12:00:00Z");
        dao.seedCode(2L, SALT, otpCodeDigest.digest(SALT, "222222"), now.plus(Duration.ofMinutes(4)));

        // 2.Act
        service.purgeExpiredCodes(now);

        // 3.Assert
        Assertions.assertTrue(dao.storedRowFor(2L).isPresent());
    }
}
