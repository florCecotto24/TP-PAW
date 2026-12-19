package ar.edu.itba.paw.webapp.security.auth.exception;

import org.springframework.security.core.AuthenticationException;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;

/** Basic/OTP authentication rejected because the email is locked out after too many failed OTP guesses. */
public final class OtpRateLimitedAuthenticationException extends AuthenticationException {

    private final long retryAfterSeconds;

    public OtpRateLimitedAuthenticationException(final OtpAttemptsExceededException cause) {
        super("otp_rate_limited", cause);
        this.retryAfterSeconds = cause.getRetryAfterSeconds();
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
