package ar.edu.itba.paw.exception.admin;

import ar.edu.itba.paw.exception.MessageKeys;

public final class AdminCannotDemoteSelfException extends AdminException {

    public AdminCannotDemoteSelfException() {
        super(MessageKeys.ADMIN_ROLE_CANNOT_DEMOTE_SELF);
    }
}
