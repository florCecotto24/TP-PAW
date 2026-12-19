package ar.edu.itba.paw.exception.user;

import ar.edu.itba.paw.exception.MessageKeys;

/** The account has not verified its email yet, so it cannot be sent a password reset code. */
public final class EmailNotVerifiedException extends UserException {

    public EmailNotVerifiedException() {
        super(MessageKeys.USER_EMAIL_NOT_VERIFIED);
    }
}
