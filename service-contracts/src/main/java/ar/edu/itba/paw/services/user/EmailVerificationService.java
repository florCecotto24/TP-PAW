package ar.edu.itba.paw.services.user;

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
     * If there is no active code, generates and sends one (e.g. login with unverified email).
     */
    void ensurePendingVerificationCode(long userId, String email, Locale locale);

    /**
     * Explicit re-send: fails if there is an active code.
     */
    void resendVerificationCode(long userId, String email, Locale locale);

    /**
     * Re-issues the verification code of a pending account ({@code PATCH /users/{id}} with
     * {@code {"emailVerified": false}}, no session needed). An already verified account, an active
     * code or a spent issuance quota are silent no-ops.
     *
     * @throws ar.edu.itba.paw.exception.user.UserNotFoundException when there is no such user
     * @throws ar.edu.itba.paw.exception.user.UserDeletedException when the account was deleted
     */
    void requestVerificationCode(long userId, Locale locale);

    /**
     * Validates the code for {@code email}, marks the account verified, and returns the user id.
     *
     * @throws ar.edu.itba.paw.exception.RydenException when the code is unknown, expired, or already consumed
     */
    long verifyEmailAndConsumeCode(String email, String code);

    /** Deletes every verification code of {@code userId}, used or not, for an account being deleted. */
    void discardCodesOf(long userId);
}
