package ar.edu.itba.paw.persistence.user;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;

/** Failed OTP attempt windows keyed by normalized email. */
public interface OtpAttemptWindowDao {

    Optional<OtpAttemptWindow> findByEmailKey(String emailKey);

    void deleteByEmailKey(String emailKey);

    /** A first failure has no row to lock: a concurrent one throws, and the caller retries in a new transaction. */
    OtpAttemptWindow registerFailure(String emailKey, Instant now, Duration lockoutWindow);
}
