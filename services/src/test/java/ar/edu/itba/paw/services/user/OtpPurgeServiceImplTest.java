package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.services.support.InMemoryEmailVerificationCodeDao;
import ar.edu.itba.paw.services.support.InMemoryOtpAttemptWindowDao;
import ar.edu.itba.paw.services.support.InMemoryPasswordResetCodeDao;

class OtpPurgeServiceImplTest {

    private static final String SALT = "0123456789abcdef0123456789abcdef";
    private static final String DIGEST = "a".repeat(64);

    private InMemoryPasswordResetCodeDao resetCodes;
    private InMemoryEmailVerificationCodeDao verificationCodes;
    private InMemoryOtpAttemptWindowDao windows;
    private OtpPurgeServiceImpl service;

    @BeforeEach
    void setUp() {
        resetCodes = new InMemoryPasswordResetCodeDao();
        verificationCodes = new InMemoryEmailVerificationCodeDao();
        windows = new InMemoryOtpAttemptWindowDao();
        final OtpAttemptLimiter limiter =
                new OtpAttemptLimiter(new StandardEnvironment(), windows, new OtpFailureRecorder(windows), Clock.systemUTC());
        service = new OtpPurgeServiceImpl(resetCodes, verificationCodes, limiter, Clock.systemUTC());
    }

    @Test
    void testPurgeExpiredDeletesTheExpiredCodesAndKeepsTheActiveOnes() {
        // 1.Arrange
        final Instant now = Instant.now();
        resetCodes.seedCode(1L, SALT, DIGEST, now.minus(1, ChronoUnit.MINUTES));
        resetCodes.seedCode(2L, SALT, DIGEST, now.plus(4, ChronoUnit.MINUTES));
        verificationCodes.seedCode(1L, SALT, DIGEST, now.minus(1, ChronoUnit.MINUTES));
        verificationCodes.seedCode(2L, SALT, DIGEST, now.plus(4, ChronoUnit.MINUTES));

        // 2.Act
        service.purgeExpired();

        // 3.Assert
        Assertions.assertTrue(resetCodes.storedRowFor(1L).isEmpty());
        Assertions.assertTrue(resetCodes.storedRowFor(2L).isPresent());
        Assertions.assertTrue(verificationCodes.storedRowFor(1L).isEmpty());
        Assertions.assertTrue(verificationCodes.storedRowFor(2L).isPresent());
    }

    @Test
    void testPurgeExpiredKeepsAResetWindowThatOutlivesTheLockoutWindow() {
        // 1.Arrange
        final Instant now = Instant.now();
        windows.seedWindow("a@example.com", now.minus(20, ChronoUnit.MINUTES));
        windows.seedWindow("login:a@example.com", now.minus(10, ChronoUnit.MINUTES));
        windows.seedWindow("reset:a@example.com", now.minus(30, ChronoUnit.MINUTES));
        windows.seedWindow("reset:b@example.com", now.minus(61, ChronoUnit.MINUTES));

        // 2.Act
        service.purgeExpired();

        // 3.Assert
        Assertions.assertTrue(windows.storedWindowFor("reset:a@example.com").isPresent());
        Assertions.assertTrue(windows.storedWindowFor("login:a@example.com").isPresent());
        Assertions.assertTrue(windows.storedWindowFor("reset:b@example.com").isEmpty());
    }
}
