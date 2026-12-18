package ar.edu.itba.paw.exception.user;

import ar.edu.itba.paw.exception.MessageKeys;

/**
 * The account cannot be deleted yet: it takes part, as rider or as owner, in a reservation that is still
 * running or in a cancelled one whose refund receipt is missing.
 */
public final class UserDeletionConflictException extends UserException {

    public UserDeletionConflictException() {
        super(MessageKeys.USER_DELETE_ACTIVE_RESERVATIONS);
    }
}
