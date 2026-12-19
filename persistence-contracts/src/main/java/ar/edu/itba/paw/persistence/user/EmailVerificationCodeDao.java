package ar.edu.itba.paw.persistence.user;

import java.time.Instant;
import java.util.List;

import ar.edu.itba.paw.models.domain.user.EmailVerificationCode;

/**
 * Email verification codes for new accounts (single active code per user). Every {@code code} here is the
 * salted HMAC of the mailed OTP (see {@code OtpCodeDigest}), stored next to its {@code salt}.
 */
public interface EmailVerificationCodeDao {

    void deleteForUser(long userId);

    void insert(long userId, String salt, String code, Instant expiresAt, Instant createdAt);

    /**
     * @return {@code true} if there was a valid row (not expired) and it was deleted
     */
    boolean deleteIfValid(long userId, String code, Instant now);

    /** The user's non-expired rows (does not delete). */
    List<EmailVerificationCode> findActiveCodes(long userId, Instant now);

    /** There is an active code for the user. */
    boolean hasActiveCode(long userId, Instant now);

    /** Deletes every row that expired before {@code now}, in one statement. */
    int deleteExpired(Instant now);
}
