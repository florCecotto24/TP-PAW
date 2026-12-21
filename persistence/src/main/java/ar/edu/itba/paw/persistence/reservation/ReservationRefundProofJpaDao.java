package ar.edu.itba.paw.persistence.reservation;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;

@Transactional(readOnly = true)
@Repository
public class ReservationRefundProofJpaDao implements ReservationRefundProofDao {

    @PersistenceContext
    private EntityManager em;

    @Override
    public List<Reservation> findReservationsWithOverdueRefundProof(final OffsetDateTime now) {
        // JOIN FETCH car + owner so callers can group by owner and read profile fields without N+1.
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.refundProofDeadlineAt IS NOT NULL "
                                + "AND r.refundProofDeadlineAt < :now "
                                + "AND r.status IN :cancelledStatuses",
                        Reservation.class)
                .setParameter("now", now)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getResultList();
    }

    @Override
    public long countOverdueRefundProofsForOwner(final long ownerUserId, final OffsetDateTime now) {
        final Number count = (Number) em.createQuery(
                        "SELECT COUNT(r) FROM Reservation r "
                                + "WHERE r.car.owner.id = :ownerUserId "
                                + "AND r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.refundProofDeadlineAt IS NOT NULL "
                                + "AND r.refundProofDeadlineAt < :now "
                                + "AND r.status IN :cancelledStatuses")
                .setParameter("ownerUserId", ownerUserId)
                .setParameter("now", now)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getSingleResult();
        return count == null ? 0L : count.longValue();
    }

    @Override
    public List<Long> findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(final OffsetDateTime now) {
        return em.createQuery(
                        "SELECT u.id FROM User u "
                                + "WHERE u.blockReason = :reason "
                                + "AND NOT EXISTS (SELECT r.id FROM Reservation r "
                                + "WHERE r.car.owner = u "
                                + "AND r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.refundProofDeadlineAt IS NOT NULL "
                                + "AND r.refundProofDeadlineAt < :now "
                                + "AND r.status IN :cancelledStatuses) "
                                + "ORDER BY u.id ASC",
                        Long.class)
                .setParameter("reason", UserBlockReason.REFUND_OVERDUE)
                .setParameter("now", now)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getResultList();
    }

    @Override
    public List<Reservation> findReservationsRequiringRefundProofForOwner(final long ownerUserId) {
        // Entity-shaped JPQL. NO deadline filter on purpose: callers want to surface a "you must upload
        // a refund receipt" badge even before the deadline expires (the owner-blocked state is a separate,
        // stricter check). JOIN FETCH r.car so callers can read r.getCar().getId() in the streaming map
        // without a per-row lazy load. Ordered by deadline ascending so callers can prioritise the most
        // urgent ones if they need a single one.
        return em.createQuery(
                        "FROM Reservation r "
                                + "JOIN FETCH r.car c "
                                + "WHERE c.owner.id = :ownerUserId "
                                + "AND r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.status IN :cancelledStatuses "
                                + "ORDER BY r.refundProofDeadlineAt ASC",
                        Reservation.class)
                .setParameter("ownerUserId", ownerUserId)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getResultList();
    }

    @Override
    public List<Reservation> findOverdueRefundProofReservationsForOwner(final long ownerUserId, final OffsetDateTime now) {
        // Entity-shaped JPQL ("entities not tables" rule). Ordered by deadline so the first row is the
        // most overdue one — the navbar banner advice uses that to deep-link the CTA when exactly one
        // overdue refund proof is pending. No JOIN FETCH: callers only read the id (the @Transactional
        // scope keeps Hibernate happy without forcing eager hydration of car/owner here).
        return em.createQuery(
                        "FROM Reservation r "
                                + "WHERE r.car.owner.id = :ownerUserId "
                                + "AND r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.refundProofDeadlineAt IS NOT NULL "
                                + "AND r.refundProofDeadlineAt < :now "
                                + "AND r.status IN :cancelledStatuses "
                                + "ORDER BY r.refundProofDeadlineAt ASC",
                        Reservation.class)
                .setParameter("ownerUserId", ownerUserId)
                .setParameter("now", now)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getResultList();
    }

    @Override
    public Map<Long, List<Long>> findOverdueRefundProofReservationIdsByOwnerIds(
            final Collection<Long> ownerUserIds,
            final OffsetDateTime now) {
        if (ownerUserIds == null || ownerUserIds.isEmpty()) {
            return Map.of();
        }
        final List<Object[]> rows = em.createQuery(
                        "SELECT r.car.owner.id, r.id FROM Reservation r "
                                + "WHERE r.car.owner.id IN :ownerUserIds "
                                + "AND r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.refundProofDeadlineAt IS NOT NULL "
                                + "AND r.refundProofDeadlineAt < :now "
                                + "AND r.status IN :cancelledStatuses "
                                + "ORDER BY r.car.owner.id ASC, r.refundProofDeadlineAt ASC",
                        Object[].class)
                .setParameter("ownerUserIds", ownerUserIds)
                .setParameter("now", now)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getResultList();
        final Map<Long, List<Long>> grouped = new java.util.HashMap<>();
        for (final Object[] row : rows) {
            grouped.computeIfAbsent((Long) row[0], ignored -> new java.util.ArrayList<>())
                    .add((Long) row[1]);
        }
        return grouped;
    }
}
