package ar.edu.itba.paw.persistence.user;

import java.time.Instant;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.user.PasswordResetCode;

/**
 * Time-boxed password reset codes (a single row per user). Every {@code code} here is the salted HMAC of the
 * mailed OTP (see {@code OtpCodeDigest}), stored next to its {@code salt}.
 */
public interface PasswordResetCodeDao {

    void deleteForUser(long userId);

    void insert(long userId, String salt, String code, Instant expiresAt, Instant createdAt);

    /**
     * @return {@code true} if there was a valid row (not expired) and it was deleted
     */
    boolean deleteIfValid(long userId, String code, Instant now);

    /** The user's non-expired row (does not delete). */
    Optional<PasswordResetCode> findActiveCode(long userId, Instant now);

    boolean hasActiveCode(long userId, Instant now);

    /** Deletes every row that expired before {@code now}, in one statement. */
    int deleteExpired(Instant now);
}
