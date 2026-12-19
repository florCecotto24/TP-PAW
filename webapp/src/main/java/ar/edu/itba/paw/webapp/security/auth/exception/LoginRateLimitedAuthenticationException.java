package ar.edu.itba.paw.webapp.security.auth.exception;

import org.springframework.security.core.AuthenticationException;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;

/** Sign-in rejected because the account is locked out after too many wrong passwords. */
public final class LoginRateLimitedAuthenticationException extends AuthenticationException {

    private final long retryAfterSeconds;

    public LoginRateLimitedAuthenticationException(final OtpAttemptsExceededException cause) {
        super("login_rate_limited", cause);
        this.retryAfterSeconds = cause.getRetryAfterSeconds();
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
