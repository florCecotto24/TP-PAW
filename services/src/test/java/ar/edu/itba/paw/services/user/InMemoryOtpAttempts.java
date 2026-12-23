package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;
import ar.edu.itba.paw.services.support.InMemoryOtpAttemptWindowDao;

/** An {@link OtpAttemptLimiter} over windows kept in memory, so the unit tests need no persistence layer. */
final class InMemoryOtpAttempts {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);

    private InMemoryOtpAttempts() {
    }

    /** Every key space (codes tried, wrong passwords, issued codes, reset requests) gets the same limit and window. */
    static OtpAttemptLimiter limiter(final int maximum, final Duration window) {
        return limiter(maximum, window, new InMemoryOtpAttemptWindowDao());
    }

    /** As {@link #limiter(int, Duration)}, over windows the test can seed and read. */
    static OtpAttemptLimiter limiter(
            final int maximum, final Duration window, final OtpAttemptWindowDao windows) {
        final StandardEnvironment environment = new StandardEnvironment();
        final long minutes = window.toMinutes();
        environment.getPropertySources().addFirst(new MapPropertySource("otp", Map.of(
                "app.validation.otp-max-failed-attempts", maximum,
                "app.validation.otp-lockout-minutes", minutes,
                "app.validation.reset-request-max", maximum,
                "app.validation.reset-request-window-minutes", minutes)));
        return new OtpAttemptLimiter(environment, windows, new OtpFailureRecorder(windows), CLOCK);
    }
}
