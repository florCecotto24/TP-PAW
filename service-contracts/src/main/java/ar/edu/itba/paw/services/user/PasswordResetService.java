package ar.edu.itba.paw.services.user;

import java.util.Locale;

/**
 * Forgot-password flow: time-boxed codes, email delivery, and password update.
 * Implementations use {@code PasswordResetCodeDao} only; account lookup and password persistence go through {@code UserService}.
 */
public interface PasswordResetService {

    /**
     * Issues a password-reset code for the given address, as when an admin provisions an account and
     * the invitee sets their own password. Unknown address and already-active code are silent no-ops.
     * It does not count against the quota of {@link #requestPasswordReset}: no stranger can ask for it.
     *
     * @return {@code true} when a new code was issued, {@code false} otherwise
     */
    boolean initiatePasswordReset(String email, Locale locale);

    /**
     * Starts password recovery for a user ({@code PATCH /users/{id}} with {@code {"password": null}}).
     * The current password keeps working until the code is used, so a stranger asking for it can only
     * send mail, and only up to the account's quota. An already-active code is a silent no-op and does not count.
     *
     * @throws ar.edu.itba.paw.exception.user.UserNotFoundException when there is no such user
     * @throws ar.edu.itba.paw.exception.user.UserDeletedException when the account was deleted
     * @throws ar.edu.itba.paw.exception.user.OtpAttemptsExceededException past the quota of requests
     */
    void requestPasswordReset(long userId, Locale locale);

    /**
     * Completes password recovery after the user provides the code and a new password pair. It checks the code
     * again but counts no attempt: {@link #matchesResetCode} already counted the one of this request.
     * It also clears the sign-in attempts, which were against the replaced password.
     */
    void completePasswordReset(String email, String code, String newPassword, String newPasswordConfirm);

    /**
     * Checks whether {@code code} is a valid, non-expired password-reset OTP for {@code email}
     * (does not consume the code). With an active code it counts an attempt before checking, and a match
     * clears the count; without one there is nothing to guess and nothing is counted.
     *
     * @throws ar.edu.itba.paw.exception.user.OtpAttemptsExceededException when the attempts ran out
     */
    boolean matchesResetCode(String email, String code);

    /** Deletes every password-reset code of {@code userId}, used or not: on account deletion and password change. */
    void discardCodesOf(long userId);
}
