package ar.edu.itba.paw.webapp.security.auth;

/**
 * Extra Spring Security authorities of the mailed account codes (password reset, email verification).
 */
public final class RydenAuthorities {

    /** Authenticated with a valid password-reset OTP (not yet consumed). */
    public static final String PASSWORD_RESET_OTP = "ROLE_PASSWORD_RESET_OTP";

    /** Authenticated with a valid email-verification code of a pending account (not yet consumed). */
    public static final String EMAIL_VERIFICATION_OTP = "ROLE_EMAIL_VERIFICATION_OTP";

    private RydenAuthorities() {
    }
}
