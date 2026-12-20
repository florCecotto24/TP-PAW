package ar.edu.itba.paw.services.support;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

/** State-based in-memory fake for {@link OtpAttemptWindowDao}: the windows live in a map keyed by email key. */
public class InMemoryOtpAttemptWindowDao implements OtpAttemptWindowDao {

    private final Map<String, OtpAttemptWindow> windowsByKey = new HashMap<>();

    /** Seeds a window opened at {@code windowStart}, as if the limiter had stored it then. */
    public void seedWindow(final String emailKey, final Instant windowStart) {
        windowsByKey.put(emailKey, OtpAttemptWindow.openedAt(emailKey, windowStart));
    }

    public Optional<OtpAttemptWindow> storedWindowFor(final String emailKey) {
        return Optional.ofNullable(windowsByKey.get(emailKey));
    }

    @Override
    public Optional<OtpAttemptWindow> findByEmailKey(final String emailKey) {
        return Optional.ofNullable(windowsByKey.get(emailKey));
    }

    @Override
    public void deleteByEmailKey(final String emailKey) {
        windowsByKey.remove(emailKey);
    }

    @Override
    public OtpAttemptWindow registerFailure(
            final String emailKey, final Instant now, final Duration lockoutWindow) {
        return windowsByKey.compute(emailKey, (key, existing) -> {
            if (existing == null) {
                return OtpAttemptWindow.openedAt(key, now);
            }
            existing.registerFailure(now, lockoutWindow);
            return existing;
        });
    }

    @Override
    public int deleteStartedBefore(final Instant cutoff) {
        final int before = windowsByKey.size();
        windowsByKey.values().removeIf(window -> window.getWindowStart().isBefore(cutoff));
        return before - windowsByKey.size();
    }
}
