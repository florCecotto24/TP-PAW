package ar.edu.itba.paw.persistence.reservation;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** Cancelled reservations whose owner still owes the refund receipt (overdue or pending), per owner or for the sweep. */
public interface ReservationRefundProofDao {

    /**
     * Reservations whose refund-proof deadline has already passed without an uploaded receipt.
     * Fetches {@code car.owner} eagerly because callers group by owner and dispatch mails per owner.
     */
    List<Reservation> findReservationsWithOverdueRefundProof(OffsetDateTime now);

    /**
     * Count of pending refund proofs (deadline already passed, no receipt) belonging to the cars of
     * {@code ownerUserId}. Used to decide whether the owner can be unblocked after uploading a proof.
     */
    long countOverdueRefundProofsForOwner(long ownerUserId, OffsetDateTime now);

    /**
     * Ids of the owners blocked for {@code REFUND_OVERDUE} who no longer owe an overdue refund proof, in
     * ascending order: the sweep lifts their block.
     */
    List<Long> findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(OffsetDateTime now);

    /**
     * Maps each owner id to the
     * ordered list of overdue refund-proof reservation ids (same ordering as the single-owner query).
     */
    Map<Long, List<Long>> findOverdueRefundProofReservationIdsByOwnerIds(
            Collection<Long> ownerUserIds, OffsetDateTime now);
}
