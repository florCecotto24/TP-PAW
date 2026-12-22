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
     * Reservations of {@code ownerUserId} that still require a refund-proof upload (no receipt yet),
     * irrespective of whether the deadline has already lapsed. Used by the owner-side hub views
     * (my-cars, owner reservations) to surface a "you must upload a refund receipt" badge for the
     * affected cars/reservations, regardless of whether the owner is already blocked.
     */
    List<Reservation> findReservationsRequiringRefundProofForOwner(long ownerUserId);

    /**
     * Reservations with an overdue refund-proof for {@code ownerUserId}. Returns the entities (JPQL
     * "entities not tables" rule) so callers can read whatever fields they need — the navbar banner
     * advice maps these to ids to deep-link the CTA when exactly one is pending. Ordered by deadline
     * ascending so the first row is the most overdue one. In practice a blocked owner has a very small
     * number of pending refund proofs (typically 1), so loading entities here is cheap.
     */
    List<Reservation> findOverdueRefundProofReservationsForOwner(long ownerUserId, OffsetDateTime now);

    /**
     * Batch variant of {@link #findOverdueRefundProofReservationsForOwner}: maps each owner id to the
     * ordered list of overdue refund-proof reservation ids (same ordering as the single-owner query).
     */
    Map<Long, List<Long>> findOverdueRefundProofReservationIdsByOwnerIds(
            Collection<Long> ownerUserIds, OffsetDateTime now);
}
