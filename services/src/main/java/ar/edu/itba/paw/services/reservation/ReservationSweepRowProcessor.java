package ar.edu.itba.paw.services.reservation;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.services.user.UserService;

/**
 * Per-row {@code REQUIRES_NEW} helpers for the reminder / owner-blocking sweeps. Extracted into their
 * own {@code @Component} so the new-transaction boundary is honoured by the Spring proxy (a self-call
 * would bypass it). Each state mutation (claiming a reminder flag, blocking an owner) commits on its own
 * BEFORE the caller sends the corresponding {@code @Async} email, so a rolled-back batch can never leave
 * an email dispatched for a change that did not persist (which would re-send on the next run), and one
 * failing row cannot roll back the rest of the batch.
 */
@Component
public class ReservationSweepRowProcessor {

    private final ReservationService reservationService;
    private final UserService userService;
    private final Clock clock;

    @Autowired
    public ReservationSweepRowProcessor(
            @Lazy final ReservationService reservationService,
            final UserService userService,
            final Clock clock) {
        this.reservationService = reservationService;
        this.userService = userService;
        this.clock = clock;
    }

    /** Atomically claims the due-payment-proof reminder for this reservation. True iff this call won it. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean claimDuePaymentProofReminder(final long reservationId) {
        return reservationService.claimPendingPaymentProofEmailSent(reservationId) > 0;
    }

    /** Atomically claims the due-refund-proof reminder for this reservation. True iff this call won it. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean claimDueRefundProofReminder(final long reservationId) {
        return reservationService.claimPendingRefundEmailSent(reservationId) > 0;
    }

    /**
     * Blocks the owner for {@link UserBlockReason#REFUND_OVERDUE} in its own transaction iff, with their row
     * locked, they exist, are not already blocked (an existing block, admin or not, keeps its reason) and
     * still owe an overdue refund proof.
     *
     * @return the owner if this call actually blocked them (so the caller can email them), else empty.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<User> blockOwnerForRefundOverdueIfEligible(final long ownerId) {
        final Optional<User> ownerOpt = userService.getUserByIdForUpdate(ownerId);
        if (ownerOpt.isEmpty() || ownerOpt.get().isBlocked()) {
            return Optional.empty();
        }
        if (reservationService.countOverdueRefundProofsForOwner(ownerId, OffsetDateTime.now(clock)) == 0L) {
            return Optional.empty();
        }
        userService.blockUser(ownerId, UserBlockReason.REFUND_OVERDUE);
        return ownerOpt;
    }

    /**
     * Lifts the owner's {@link UserBlockReason#REFUND_OVERDUE} block in its own transaction iff, with their
     * row locked, they no longer owe an overdue refund proof. An admin block is never lifted here.
     *
     * @return whether this call unblocked the owner.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean unblockOwnerIfNoOverdueRefundProof(final long ownerId, final OffsetDateTime now) {
        if (userService.getUserByIdForUpdate(ownerId).isEmpty()) {
            return false;
        }
        if (reservationService.countOverdueRefundProofsForOwner(ownerId, now) > 0L) {
            return false;
        }
        return userService.unblockUserIfBlockedFor(ownerId, UserBlockReason.REFUND_OVERDUE);
    }
}
