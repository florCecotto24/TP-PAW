package ar.edu.itba.paw.exception.admin;

import ar.edu.itba.paw.exception.MessageKeys;

public final class AdminCannotDemoteGrantorException extends AdminException {

    public AdminCannotDemoteGrantorException() {
        super(MessageKeys.ADMIN_ROLE_CANNOT_DEMOTE_GRANTOR);
    }
}
