package ar.edu.itba.paw.webapp.security.auth.exception;

import org.springframework.security.core.AuthenticationException;

/** Verified account without a stored password: it signs in only after setting one with a reset code. */
public final class PasswordResetRequiredAuthenticationException extends AuthenticationException {

    public PasswordResetRequiredAuthenticationException() {
        super("password_reset_required");
    }
}
