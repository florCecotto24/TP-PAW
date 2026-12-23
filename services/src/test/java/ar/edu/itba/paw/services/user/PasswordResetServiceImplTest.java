package ar.edu.itba.paw.services.user;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
import org.springframework.security.crypto.password.PasswordEncoder;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.util.rules.SupportedLocales;
import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.exception.user.PasswordResetCodeInvalidException;
import ar.edu.itba.paw.exception.user.RegistrationPasswordException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.util.security.OtpCodeDigest;
import ar.edu.itba.paw.models.domain.user.PasswordResetCode;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.policy.UserValidationPolicy;
import ar.edu.itba.paw.policy.VerificationCodePolicy;

import ar.edu.itba.paw.services.support.InMemoryPasswordResetCodeDao;
import ar.edu.itba.paw.services.support.RecordingEmailService;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceImplTest {

    private static final long USER_ID = 7L;
    private static final int MAX_ATTEMPTS = 8;
    private static final int OVERLAPPING_ATTEMPTS = 40;
    private static final String EMAIL = "user@example.com";
    private static final String SALT = "0123456789abcdef0123456789abcdef";
    private static final String OTHER_SALT = "fedcba9876543210fedcba9876543210";
    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

    private final OtpCodeDigest otpCodeDigest =
            new OtpCodeDigest("unit-test-otp-pepper-at-least-32-bytes".getBytes(StandardCharsets.UTF_8));

    // In-memory fake: the persisted digest row is the observable — tests
    // read it back through the fake's stored state instead of capturing mock interactions.
    private InMemoryPasswordResetCodeDao dao;
    private RecordingEmailService emailService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private UserService userService;

    @Mock
    private UserLocaleService userLocaleService;

    private OtpAttemptLimiter limiter;
    private PasswordResetServiceImpl service;
    private UserValidationPolicy validationPolicy;

    @BeforeEach
    void setUp() {
        dao = new InMemoryPasswordResetCodeDao();
        emailService = RecordingEmailService.create();
        validationPolicy = UserValidationPolicy.fromValidatedConfiguration(
                8, 72, 200, 50, 30, 500, "^[0-9+]+$");
        limiter = InMemoryOtpAttempts.limiter(MAX_ATTEMPTS, Duration.ofMinutes(15));
        service = serviceOver(dao);
    }

    private static User verifiedUser() {
        return User.builder().id(USER_ID).email(EMAIL).forename("Ada").surname("Lovelace")
                .emailValidated(true).build();
    }

    private static User unverifiedUser() {
        return User.builder().id(USER_ID).email(EMAIL).forename("Ada").surname("Lovelace")
                .emailValidated(false).build();
    }

    private PasswordResetServiceImpl serviceOver(final InMemoryPasswordResetCodeDao codes) {
        return new PasswordResetServiceImpl(
                codes, emailService, passwordEncoder, validationPolicy,
                VerificationCodePolicy.fromValidatedConfiguration(6, 5), userService,
                userLocaleService,
                limiter,
                otpCodeDigest,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void testInitiatePasswordResetReturnsFalseWhenUserMissing() {
        // 1.Arrange
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.empty());

        // 2.Act
        final boolean result = service.initiatePasswordReset("  USER@Example.COM ", Locale.ENGLISH);

        // 3.Assert
        Assertions.assertFalse(result);
    }

    @Test
    void testInitiatePasswordResetNoOpsWhenActiveCodeAlreadyExists() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        final String existingDigest = otpCodeDigest.digest(SALT, "111111");
        dao.seedCode(USER_ID, SALT, existingDigest, NOW.plus(Duration.ofMinutes(5)));

        // 2.Act
        final boolean result = service.initiatePasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertFalse(result);
        Assertions.assertEquals(Optional.of(existingDigest), dao.storedCodeFor(USER_ID),
                "the still-active digest must be kept untouched");
    }

    @Test
    void testInitiatePasswordResetPersistsCodeDigestOnly() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH)).thenReturn(new Locale("es"));

        // 2.Act
        final boolean result = service.initiatePasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(result);
        final String stored = dao.storedCodeFor(USER_ID).orElseThrow();
        Assertions.assertTrue(stored.matches("[0-9a-f]{64}"),
                "the persisted row must be the HMAC hex digest, never the plaintext code");
    }

    @Test
    void testInitiatePasswordResetReissuesWhenStoredCodeExpired() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, "EXPIRED-SENTINEL", NOW.minusSeconds(60));
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, SupportedLocales.DEFAULT))
                .thenAnswer(invocation -> invocation.getArgument(1));

        // 2.Act
        final boolean result = service.initiatePasswordReset(EMAIL, null);

        // 3.Assert
        Assertions.assertTrue(result);
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).orElseThrow().matches("[0-9a-f]{64}"),
                "the expired row must be replaced by a fresh digest");
    }

    @Test
    void testInitiatePasswordResetStoresNoCodeWhenTheAccountWasDeletedWhileWaiting() {
        // 1.Arrange
        final User found = verifiedUser();
        final User deleted = verifiedUser();
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(found));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(deleted));

        // 2.Act
        final boolean result = service.initiatePasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertFalse(result);
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty());
    }

    @Test
    void testCompletePasswordResetThrowsWhenUserMissing() {
        // 1.Arrange
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.empty());

        // 2.Act
        final UserNotFoundException ex = Assertions.assertThrows(UserNotFoundException.class,
                () -> service.completePasswordReset(EMAIL, "123456", "newPass12", "newPass12"));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_ACCOUNT_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    void testCompletePasswordResetThrowsWhenPasswordsDoNotMatch() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        // 2.Act
        final RegistrationPasswordException ex = Assertions.assertThrows(RegistrationPasswordException.class,
                () -> service.completePasswordReset(EMAIL, "123456", "newPass12", "different"));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_REGISTRATION_PASSWORD_MISMATCH, ex.getMessageCode());
    }

    @Test
    void testCompletePasswordResetThrowsWhenNewPasswordIsNull() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        // 2.Act / 3.Assert
        Assertions.assertThrows(RegistrationPasswordException.class,
                () -> service.completePasswordReset(EMAIL, "123456", null, "x"));
    }

    @Test
    void testCompletePasswordResetThrowsWhenConfirmationIsNull() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        // 2.Act / 3.Assert
        Assertions.assertThrows(RegistrationPasswordException.class,
                () -> service.completePasswordReset(EMAIL, "123456", "x", null));
    }

    @Test
    void testCompletePasswordResetThrowsWhenPasswordTooShort() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));

        // 2.Act
        final RegistrationPasswordException ex = Assertions.assertThrows(RegistrationPasswordException.class,
                () -> service.completePasswordReset(EMAIL, "123456", "short", "short"));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_REGISTRATION_PASSWORD_TOO_SHORT, ex.getMessageCode());
        Assertions.assertArrayEquals(new Object[]{8}, ex.getMessageArgs());
    }

    @Test
    void testCompletePasswordResetThrowsWhenPasswordTooLong() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        final String tooLong = "a".repeat(73);

        // 2.Act
        final RegistrationPasswordException ex = Assertions.assertThrows(RegistrationPasswordException.class,
                () -> service.completePasswordReset(EMAIL, "123456", tooLong, tooLong));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_REGISTRATION_PASSWORD_TOO_LONG, ex.getMessageCode());
        Assertions.assertArrayEquals(new Object[]{72}, ex.getMessageArgs());
    }

    @Test
    void testCompletePasswordResetThrowsWhenPasswordIsOnlySpaces() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        final String spaces = " ".repeat(10);

        // 2.Act
        final RegistrationPasswordException ex = Assertions.assertThrows(RegistrationPasswordException.class,
                () -> service.completePasswordReset(EMAIL, "123456", spaces, spaces));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_REGISTRATION_PASSWORD_TOO_SHORT, ex.getMessageCode());
    }

    @Test
    void testCompletePasswordResetThrowsWhenPasswordExceeds72Bytes() {
        // 1.Arrange — 40 characters, 80 bytes
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        final String accented = "\u00e1".repeat(40);

        // 2.Act
        final RegistrationPasswordException ex = Assertions.assertThrows(RegistrationPasswordException.class,
                () -> service.completePasswordReset(EMAIL, "123456", accented, accented));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_REGISTRATION_PASSWORD_TOO_LONG, ex.getMessageCode());
    }

    @Test
    void testCompletePasswordResetThrowsWhenCodeIsInvalid() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                NOW.plus(Duration.ofMinutes(5)));

        // 2.Act
        final PasswordResetCodeInvalidException ex = Assertions.assertThrows(
                PasswordResetCodeInvalidException.class,
                () -> service.completePasswordReset(EMAIL, "badcde", "newPass12", "newPass12"));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_PASSWORD_RESET_CODE_INVALID, ex.getMessageCode());
        Assertions.assertEquals(Optional.of(otpCodeDigest.digest(SALT, "123456")), dao.storedCodeFor(USER_ID),
                "an invalid code must not delete the user's reset code");
    }

    @Test
    void testCompletePasswordResetRejectsAnExpiredCode() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().minus(Duration.ofSeconds(1)));

        // 2.Act / 3.Assert
        Assertions.assertThrows(PasswordResetCodeInvalidException.class,
                () -> service.completePasswordReset(EMAIL, "123456", "newPass12", "newPass12"));
    }

    @Test
    void testCompletePasswordResetRejectsACodeAlreadyUsed() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                Instant.now().plus(Duration.ofMinutes(5)));
        Mockito.when(passwordEncoder.encode("newPass12")).thenReturn("hashed");
        service.completePasswordReset(EMAIL, "123456", "newPass12", "newPass12");

        // 2.Act / 3.Assert
        Assertions.assertThrows(PasswordResetCodeInvalidException.class,
                () -> service.completePasswordReset(EMAIL, "123456", "otherPass12", "otherPass12"));
    }

    @Test
    void testCompletePasswordResetConsumesResetCodeOnHappyPath() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                NOW.plus(Duration.ofMinutes(5)));
        Mockito.when(passwordEncoder.encode("newPass12")).thenReturn("hashed");

        // 2.Act
        service.completePasswordReset(EMAIL, "123456", "newPass12", "newPass12");

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty(),
                "the reset code must be consumed (deleted) once the password is replaced");
    }

    @Test
    void testCompletePasswordResetKeepsTheCodeWhenTheAccountWasDeletedWhileWaiting() {
        // 1.Arrange
        final User found = verifiedUser();
        final User deleted = verifiedUser();
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(found));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(deleted));
        final String digest = otpCodeDigest.digest(SALT, "123456");
        dao.seedCode(USER_ID, SALT, digest, NOW.plus(Duration.ofMinutes(5)));

        // 2.Act
        final UserNotFoundException ex = Assertions.assertThrows(UserNotFoundException.class,
                () -> service.completePasswordReset(EMAIL, "123456", "newPass12", "newPass12"));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.USER_ACCOUNT_NOT_FOUND, ex.getMessageCode());
        Assertions.assertEquals(Optional.of(digest), dao.storedCodeFor(USER_ID),
                "the account must be checked under the lock, before the code is consumed");
    }

    @Test
    void testRequestPasswordResetStoresACodeForTheUser() {
        // 1.Arrange
        accountIs(verifiedUser());
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH)).thenReturn(Locale.ENGLISH);

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isPresent());
    }

    @Test
    void testRequestPasswordResetKeepsAnActiveCode() {
        // 1.Arrange
        accountIs(verifiedUser());
        final String existingDigest = otpCodeDigest.digest(SALT, "111111");
        dao.seedCode(USER_ID, SALT, existingDigest, NOW.plus(Duration.ofMinutes(5)));

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertEquals(Optional.of(existingDigest), dao.storedCodeFor(USER_ID));
    }

    @Test
    void testRequestPasswordResetPastTheQuotaMailsNothing() {
        // 1.Arrange
        useUpTheResetRequests();

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(emailService.mailedResetCodes().isEmpty());
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty());
    }

    @Test
    void testRequestPasswordResetCountsAgainstTheQuota() {
        // 1.Arrange
        accountIs(verifiedUser());
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH)).thenReturn(Locale.ENGLISH);
        for (int i = 1; i < MAX_ATTEMPTS; i++) {
            limiter.registerResetRequest(EMAIL);
        }

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> limiter.registerResetRequest(EMAIL));
    }

    @Test
    void testRequestPasswordResetWithAnActiveCodeDoesNotCountAgainstTheQuota() {
        // 1.Arrange
        accountIs(verifiedUser());
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH)).thenReturn(Locale.ENGLISH);
        for (int i = 0; i <= MAX_ATTEMPTS; i++) {
            service.requestPasswordReset(EMAIL, Locale.ENGLISH);
        }
        service.discardCodesOf(USER_ID);

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertEquals(2, emailService.mailedResetCodes().size());
    }

    @Test
    void testInitiatePasswordResetIssuesACodeThoughTheQuotaRanOut() {
        // 1.Arrange
        useUpTheResetRequests();
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH)).thenReturn(Locale.ENGLISH);

        // 2.Act
        final boolean issued = service.initiatePasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(issued);
    }

    @Test
    void testRequestPasswordResetForAnUnknownAddressMailsNothing() {
        // 1.Arrange
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.empty());

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(emailService.mailedResetCodes().isEmpty());
    }

    @Test
    void testRequestPasswordResetOfAnUnverifiedAccountMailsNothing() {
        // 1.Arrange
        accountIs(unverifiedUser());

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty());
        Assertions.assertTrue(emailService.mailedResetCodes().isEmpty());
    }

    @Test
    void testRequestPasswordResetOfAnUnverifiedAccountDoesNotCountAgainstTheQuota() {
        // 1.Arrange
        accountIs(unverifiedUser());
        for (int i = 0; i <= MAX_ATTEMPTS; i++) {
            service.requestPasswordReset(EMAIL, Locale.ENGLISH);
        }
        accountIs(verifiedUser());
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH)).thenReturn(Locale.ENGLISH);

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertEquals(1, emailService.mailedResetCodes().size());
    }

    @Test
    void testInitiatePasswordResetIssuesNothingForAnUnverifiedAccount() {
        // 1.Arrange
        accountIs(unverifiedUser());

        // 2.Act
        final boolean issued = service.initiatePasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertFalse(issued);
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty());
        Assertions.assertTrue(emailService.mailedResetCodes().isEmpty());
    }

    @Test
    void testRequestPasswordResetStoresNoCodeForADeletedAccount() {
        // 1.Arrange
        final User deleted = verifiedUser();
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(verifiedUser()));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(deleted));

        // 2.Act
        service.requestPasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        Assertions.assertTrue(dao.storedCodeFor(USER_ID).isEmpty());
    }

    @Test
    void testInitiatePasswordResetStoresTheSaltedDigestOfTheMailedCode() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH)).thenReturn(Locale.ENGLISH);

        // 2.Act
        service.initiatePasswordReset(EMAIL, Locale.ENGLISH);

        // 3.Assert
        final PasswordResetCode stored = dao.storedRowFor(USER_ID).orElseThrow();
        Assertions.assertEquals(
                otpCodeDigest.digest(stored.getSalt(), emailService.mailedResetCodes().get(0)), stored.getCode());
    }

    @Test
    void testCompletePasswordResetAcceptsTheMailedCode() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        Mockito.when(userLocaleService.resolveMailLocaleOrElse(USER_ID, Locale.ENGLISH)).thenReturn(Locale.ENGLISH);
        service.initiatePasswordReset(EMAIL, Locale.ENGLISH);
        final String mailed = emailService.mailedResetCodes().get(0);

        // 2.Act
        service.completePasswordReset(EMAIL, mailed, "newPass12", "newPass12");

        // 3.Assert
        Assertions.assertTrue(dao.storedRowFor(USER_ID).isEmpty());
    }

    @Test
    void testCompletePasswordResetRejectsTheRightCodeUnderAnotherSalt() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, OTHER_SALT, otpCodeDigest.digest(SALT, "123456"),
                NOW.plus(Duration.ofMinutes(5)));

        // 2.Act / 3.Assert
        Assertions.assertThrows(
                PasswordResetCodeInvalidException.class,
                () -> service.completePasswordReset(EMAIL, "123456", "newPass12", "newPass12"));
    }

    @Test
    void testMatchesResetCodeKeepsTheMatchedCode() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                NOW.plus(Duration.ofMinutes(5)));

        // 2.Act
        final boolean result = service.matchesResetCode(EMAIL, " 123456 ");

        // 3.Assert
        Assertions.assertTrue(result);
        Assertions.assertTrue(dao.storedRowFor(USER_ID).isPresent());
    }

    @Test
    void testMatchesResetCodeRejectsTheRightCodeUnderAnotherSalt() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, OTHER_SALT, otpCodeDigest.digest(SALT, "123456"),
                NOW.plus(Duration.ofMinutes(5)));

        // 2.Act
        final boolean result = service.matchesResetCode(EMAIL, "123456");

        // 3.Assert
        Assertions.assertFalse(result);
    }

    @Test
    void testMatchesResetCodeRejectsTheRightCodeAfterTheLastAttempt() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                NOW.plus(Duration.ofMinutes(5)));
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            limiter.registerAttempt(EMAIL);
        }

        // 2.Act / 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> service.matchesResetCode(EMAIL, "123456"));
    }

    @Test
    void testMatchesResetCodeClearsTheAttemptsOnAMatch() {
        // 1.Arrange
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        dao.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                NOW.plus(Duration.ofMinutes(5)));
        for (int i = 1; i < MAX_ATTEMPTS; i++) {
            limiter.registerAttempt(EMAIL);
        }

        // 2.Act
        final boolean eighth = service.matchesResetCode(EMAIL, "123456");

        // 3.Assert
        Assertions.assertTrue(eighth);
        Assertions.assertDoesNotThrow(() -> limiter.registerAttempt(EMAIL));
    }

    @Test
    void testMatchesResetCodeRejectsEveryAttemptPastTheLimitWhenTheyOverlap() {
        // 1.Arrange — every check of the code starts the next attempt before it ends; only the last one is right.
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        final AtomicInteger sent = new AtomicInteger();
        final AtomicInteger rejected = new AtomicInteger();
        final InMemoryPasswordResetCodeDao overlapping = new InMemoryPasswordResetCodeDao() {
            @Override
            public Optional<PasswordResetCode> findActiveCode(final long userId, final Instant now) {
                sendNextCode(sent, rejected);
                return super.findActiveCode(userId, now);
            }
        };
        overlapping.seedCode(USER_ID, SALT, otpCodeDigest.digest(SALT, "123456"),
                NOW.plus(Duration.ofMinutes(5)));
        service = serviceOver(overlapping);

        // 2.Act
        while (sent.get() < OVERLAPPING_ATTEMPTS) {
            sendNextCode(sent, rejected);
        }

        // 3.Assert
        Assertions.assertEquals(OVERLAPPING_ATTEMPTS - MAX_ATTEMPTS, rejected.get());
    }

    @Test
    void testMatchesResetCodeCountsNothingWithoutAnActiveCode() {
        // 1.Arrange — a wrong password before the account asks for a code; one more attempt would throw
        final User user = verifiedUser();
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            limiter.registerAttempt(EMAIL);
        }

        // 2.Act
        final boolean result = service.matchesResetCode(EMAIL, "wrong-pass-12");

        // 3.Assert
        Assertions.assertFalse(result);
    }

    private void accountIs(final User user) {
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
    }

    private void useUpTheResetRequests() {
        accountIs(verifiedUser());
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            limiter.registerResetRequest(EMAIL);
        }
    }

    private void sendNextCode(final AtomicInteger sent, final AtomicInteger rejected) {
        final int attempt = sent.incrementAndGet();
        if (attempt > OVERLAPPING_ATTEMPTS) {
            return;
        }
        try {
            service.matchesResetCode(EMAIL, attempt == OVERLAPPING_ATTEMPTS ? "123456" : "000000");
        } catch (final OtpAttemptsExceededException pastTheLimit) {
            rejected.incrementAndGet();
        }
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
