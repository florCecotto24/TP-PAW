package ar.edu.itba.paw.exception.user;

import ar.edu.itba.paw.exception.MessageKeys;

/** The account is the only admin left: deleting it would leave nobody to moderate the platform. */
public final class LastAdminDeletionException extends UserException {

    public LastAdminDeletionException() {
        super(MessageKeys.USER_DELETE_LAST_ADMIN);
    }
}
