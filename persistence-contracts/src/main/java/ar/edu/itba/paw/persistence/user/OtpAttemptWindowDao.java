package ar.edu.itba.paw.persistence.user;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;

/**
 * OTP attempt windows, one per key: a normalized email, bare or prefixed by what is counted
 * ({@code login:}, {@code reset:}, {@code issue:}).
 */
public interface OtpAttemptWindowDao {

    /** The window of {@code emailKey}, expired or not, if it has one. */
    Optional<OtpAttemptWindow> findByEmailKey(String emailKey);

    /** Deleting a window that is already gone, also by a concurrent transaction, does nothing. */
    void deleteByEmailKey(String emailKey);

    /** The first one has no row to lock: a concurrent one throws, and the caller retries in a new transaction. */
    OtpAttemptWindow registerFailure(String emailKey, Instant now, Duration lockoutWindow);

    /**
     * Deletes, in one statement, every window opened before {@code cutoff}
     * (see {@link OtpAttemptWindow#latestExpiredStart}).
     */
    int deleteStartedBefore(Instant cutoff);
}
