package ar.edu.itba.paw.services.user;

import java.time.Instant;
import java.util.Locale;

import ar.edu.itba.paw.services.email.EmailService;
/**
 * Email verification codes during registration and first-login flows.
 * Implementations use {@code EmailVerificationCodeDao} only; user rows and mail go through {@code UserService} and {@code EmailService}.
 */
public interface EmailVerificationService {

    /** Invalidates previous codes and sends a new one (step 2 of registration). */
    void issueFreshVerificationCode(long userId, String email, Locale locale);

    /**
     * Re-issues the verification code of a pending account ({@code POST /users} with the verification-code type,
     * no session needed). It never tells whether the address has an account: an unknown or deleted address, an
     * already verified account, an active code and a spent issuance quota are all silent no-ops.
     */
    void requestVerificationCode(String email, Locale locale);

    /**
     * Whether {@code code} is an active verification code of the pending account of {@code email}, without
     * using it up ({@code Basic email:code}). Counts an attempt before checking while the account has an active
     * code; a right code clears the count. An unknown, verified or deleted account is {@code false}.
     *
     * @throws ar.edu.itba.paw.exception.user.OtpAttemptsExceededException when the attempts ran out
     */
    boolean matchesVerificationCode(String email, String code);

    /**
     * Validates the code for {@code email}, marks the account verified, and returns the user id
     * ({@code PATCH /users/{id}} with {@code emailVerified: true}). Counts an
     * attempt before checking; a right code clears the count.
     *
     * @throws ar.edu.itba.paw.exception.user.OtpAttemptsExceededException when the attempts ran out
     * @throws ar.edu.itba.paw.exception.RydenException when the code is unknown, expired, or already consumed
     */
    long verifyEmailAndConsumeCode(String email, String code);

    /** Deletes every verification code of {@code userId}, used or not, for an account being deleted. */
    void discardCodesOf(long userId);

    /** Deletes the verification codes that expired before {@code now} and returns how many. */
    int purgeExpiredCodes(Instant now);
}
