package ar.edu.itba.paw.exception.admin;

import ar.edu.itba.paw.exception.MessageKeys;

/**
 * The owner still owes the receipt of a refund past its deadline: lifting the block would only last until the
 * next sweep, which blocks them again.
 */
public final class AdminCannotUnblockRefundDebtorException extends AdminException {

    public AdminCannotUnblockRefundDebtorException() {
        super(MessageKeys.ADMIN_UNBLOCK_REFUNDS_OVERDUE);
    }
}
