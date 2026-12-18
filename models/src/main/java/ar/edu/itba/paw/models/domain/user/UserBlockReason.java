package ar.edu.itba.paw.models.domain.user;

/**
 * Why a {@link User} is blocked, stored in {@code users.block_reason} (non-null iff {@code blocked}).
 * Only {@link #REFUND_OVERDUE} blocks clear themselves; an {@link #ADMIN} block stays until an admin lifts it.
 */
public enum UserBlockReason {

    /** Blocked by an administrator; only an administrator unblocks. */
    ADMIN,

    /** Blocked by the sweep for an overdue refund receipt; cleared once no refund receipt is overdue. */
    REFUND_OVERDUE
}
