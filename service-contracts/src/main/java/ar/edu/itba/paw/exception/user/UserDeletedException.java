package ar.edu.itba.paw.exception.user;

import ar.edu.itba.paw.exception.MessageKeys;

/** The target account was deleted: it can still be read, but it can no longer be changed, blocked or unblocked. */
public final class UserDeletedException extends UserException {

    public UserDeletedException() {
        super(MessageKeys.USER_ACCOUNT_DELETED);
    }
}
