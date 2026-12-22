package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.services.support.InMemoryOtpAttemptWindowDao;

class OtpPurgeServiceImplTest {

    private InMemoryOtpAttemptWindowDao windows;
    private OtpPurgeServiceImpl service;

    @BeforeEach
    void setUp() {
        windows = new InMemoryOtpAttemptWindowDao();
        final OtpAttemptLimiter limiter =
                new OtpAttemptLimiter(new StandardEnvironment(), windows, new OtpFailureRecorder(windows), Clock.systemUTC());
        service = new OtpPurgeServiceImpl(Mockito.mock(PasswordResetService.class),
                Mockito.mock(EmailVerificationService.class), limiter, Clock.systemUTC());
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
