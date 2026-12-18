package ar.edu.itba.paw.services.user;

import java.util.Locale;

/**
 * Forgot-password flow: time-boxed codes, email delivery, and password update.
 * Implementations use {@code PasswordResetCodeDao} only; account lookup and password persistence go through {@code UserService}.
 */
public interface PasswordResetService {

    /**
     * Starts password recovery for the given address. Anti-enumeration: never throws to reveal account
     * state; unknown address and already-active code are silent no-ops. The caller always responds 200.
     *
     * @return {@code true} when a new code was issued, {@code false} otherwise (caller must not branch on this)
     */
    boolean initiatePasswordReset(String email, Locale locale);

    /** Completes password recovery after the user provides the code and a new password pair. */
    void completePasswordReset(String email, String code, String newPassword, String newPasswordConfirm);

    /**
     * Checks whether {@code code} is a valid, non-expired password-reset OTP for {@code email}
     * (does not consume the code).
     */
    boolean matchesResetCode(String email, String code);

    /** Deletes every password-reset code of {@code userId}, used or not, for an account being deleted. */
    void discardCodesOf(long userId);
}
