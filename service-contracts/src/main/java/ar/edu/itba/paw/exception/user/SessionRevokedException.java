package ar.edu.itba.paw.exception.user;

import ar.edu.itba.paw.exception.MessageKeys;

/** The caller's credentials changed after they signed in, so their session no longer holds. */
public final class SessionRevokedException extends UserException {

    public SessionRevokedException() {
        super(MessageKeys.AUTH_TOKEN_INVALID);
    }
}
