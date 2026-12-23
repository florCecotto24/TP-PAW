package ar.edu.itba.paw.services.user;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

/** An {@link OtpAttemptLimiter} over windows kept in memory, so the unit tests need no persistence layer. */
final class InMemoryOtpAttempts {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);

    private InMemoryOtpAttempts() {
    }

    /** Every key space (codes tried, wrong passwords, issued codes, reset requests) gets the same limit and window. */
    static OtpAttemptLimiter limiter(final int maximum, final Duration window) {
        final StandardEnvironment environment = new StandardEnvironment();
        final long minutes = window.toMinutes();
        environment.getPropertySources().addFirst(new MapPropertySource("otp", Map.of(
                "app.validation.otp-max-failed-attempts", maximum,
                "app.validation.otp-lockout-minutes", minutes,
                "app.validation.reset-request-max", maximum,
                "app.validation.reset-request-window-minutes", minutes)));
        final WindowDao windows = new WindowDao();
        return new OtpAttemptLimiter(environment, windows, new OtpFailureRecorder(windows), CLOCK);
    }

    private static final class WindowDao implements OtpAttemptWindowDao {

        private final Map<String, OtpAttemptWindow> windows = new ConcurrentHashMap<>();

        @Override
        public Optional<OtpAttemptWindow> findByEmailKey(final String emailKey) {
            return Optional.ofNullable(windows.get(emailKey));
        }

        @Override
        public void deleteByEmailKey(final String emailKey) {
            windows.remove(emailKey);
        }

        @Override
        public OtpAttemptWindow registerFailure(final String emailKey, final Instant now, final Duration lockoutWindow) {
            return windows.compute(emailKey, (key, existing) -> {
                if (existing == null) {
                    return OtpAttemptWindow.openedAt(key, now);
                }
                existing.registerFailure(now, lockoutWindow);
                return existing;
            });
        }

        @Override
        public int deleteStartedBefore(final Instant cutoff) {
            final int before = windows.size();
            windows.values().removeIf(window -> window.getWindowStart().isBefore(cutoff));
            return before - windows.size();
        }
    }
}
