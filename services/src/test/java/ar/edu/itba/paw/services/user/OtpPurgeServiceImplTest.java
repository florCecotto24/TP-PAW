package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.services.support.InMemoryOtpAttemptWindowDao;

class OtpPurgeServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private InMemoryOtpAttemptWindowDao windows;
    private OtpPurgeServiceImpl service;

    @BeforeEach
    void setUp() {
        windows = new InMemoryOtpAttemptWindowDao();
        final OtpAttemptLimiter limiter =
                new OtpAttemptLimiter(new StandardEnvironment(), windows, new OtpFailureRecorder(windows), CLOCK);
        service = new OtpPurgeServiceImpl(Mockito.mock(PasswordResetService.class),
                Mockito.mock(EmailVerificationService.class), limiter, CLOCK);
    }

    @Test
    void testPurgeExpiredKeepsAResetWindowThatOutlivesTheLockoutWindow() {
        // 1.Arrange
        windows.seedWindow("a@example.com", NOW.minus(20, ChronoUnit.MINUTES));
        windows.seedWindow("login:a@example.com", NOW.minus(10, ChronoUnit.MINUTES));
        windows.seedWindow("reset:a@example.com", NOW.minus(30, ChronoUnit.MINUTES));
        windows.seedWindow("reset:b@example.com", NOW.minus(61, ChronoUnit.MINUTES));

        // 2.Act
        service.purgeExpired();

        // 3.Assert
        Assertions.assertTrue(windows.storedWindowFor("reset:a@example.com").isPresent());
        Assertions.assertTrue(windows.storedWindowFor("login:a@example.com").isPresent());
        Assertions.assertTrue(windows.storedWindowFor("reset:b@example.com").isEmpty());
    }
}
