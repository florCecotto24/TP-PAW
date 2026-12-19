package ar.edu.itba.paw.services.user;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.models.domain.user.User;

class PasswordLoginServiceImplTest {

    private static final int MAX_ATTEMPTS = 8;
    private static final String EMAIL = "ada@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String WRONG_PASSWORD = "wrong-pass-12";

    private final User user = User.builder()
            .id(7L).email(EMAIL).forename("Ada").surname("Lovelace").passwordHash("hash of " + PASSWORD).build();

    private OtpAttemptLimiter limiter;
    private PasswordLoginServiceImpl service;

    @BeforeEach
    void setUp() {
        limiter = OtpAttemptLimiter.forTests(MAX_ATTEMPTS, Duration.ofMinutes(15));
        service = new PasswordLoginServiceImpl(new PrefixEncoder(), limiter);
    }

    @Test
    void testMatchesPasswordRejectsTheRightPasswordAfterTheLastAttempt() {
        // 1.Arrange
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            Assertions.assertFalse(service.matchesPassword(user, WRONG_PASSWORD));
        }

        // 2.Act / 3.Assert
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> service.matchesPassword(user, PASSWORD));
    }

    @Test
    void testMatchesPasswordClearsTheAttemptsOnAMatch() {
        // 1.Arrange
        for (int i = 1; i < MAX_ATTEMPTS; i++) {
            Assertions.assertFalse(service.matchesPassword(user, WRONG_PASSWORD));
        }

        // 2.Act
        final boolean eighth = service.matchesPassword(user, PASSWORD);

        // 3.Assert
        Assertions.assertTrue(eighth);
        Assertions.assertTrue(service.matchesPassword(user, PASSWORD));
    }

    @Test
    void testMatchesPasswordLeavesTheCodeAttemptsAsTheyWere() {
        // 1.Arrange
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            limiter.registerAttempt(EMAIL);
        }

        // 2.Act
        final boolean matches = service.matchesPassword(user, PASSWORD);

        // 3.Assert
        Assertions.assertTrue(matches);
        Assertions.assertThrows(OtpAttemptsExceededException.class, () -> limiter.registerAttempt(EMAIL));
    }

    @Test
    void testMatchesPasswordComparesOnlyTheAllowedAttemptsWhenTheyOverlap() {
        // 1.Arrange — every comparison starts the next attempt before it ends.
        final AtomicInteger sent = new AtomicInteger();
        final AtomicInteger compared = new AtomicInteger();
        service = new PasswordLoginServiceImpl(new PrefixEncoder() {
            @Override
            public boolean matches(final CharSequence rawPassword, final String encodedPassword) {
                compared.incrementAndGet();
                sendWrongPassword(sent);
                return super.matches(rawPassword, encodedPassword);
            }
        }, limiter);

        // 2.Act
        while (sent.get() < 40) {
            sendWrongPassword(sent);
        }

        // 3.Assert
        Assertions.assertEquals(MAX_ATTEMPTS, compared.get());
    }

    @Test
    void testMatchesPasswordRejectsAnAccountWithoutOne() {
        // 1.Arrange
        final User withoutPassword = User.identities(7L, EMAIL, "Ada", "Lovelace");

        // 2.Act / 3.Assert
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.matchesPassword(withoutPassword, PASSWORD));
    }

    private void sendWrongPassword(final AtomicInteger sent) {
        if (sent.getAndIncrement() >= 40) {
            return;
        }
        try {
            service.matchesPassword(user, WRONG_PASSWORD);
        } catch (final OtpAttemptsExceededException expectedPastTheLimit) {
            Assertions.assertTrue(sent.get() > MAX_ATTEMPTS);
        }
    }

    private static class PrefixEncoder implements PasswordEncoder {

        @Override
        public String encode(final CharSequence rawPassword) {
            return "hash of " + rawPassword;
        }

        @Override
        public boolean matches(final CharSequence rawPassword, final String encodedPassword) {
            return encode(rawPassword).equals(encodedPassword);
        }
    }
}
