package ar.edu.itba.paw.models.dto.reservation;

/**
 * Outcome of a rider confirming the payment of a pending reservation, decided on the locked row.
 */
public enum PaymentConfirmation {
    ACCEPTED,
    NOT_FOUND,
    NOT_PENDING,
    RECEIPT_MISSING,
    DEADLINE_PASSED
}
