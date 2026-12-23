package ar.edu.itba.paw.persistence.reservation;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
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
                        "FROM User u "
                                + "WHERE u.blockReason = :reason "
                                + "AND NOT EXISTS (SELECT r FROM Reservation r "
                                + "WHERE r.car.owner = u "
                                + "AND r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.refundProofDeadlineAt IS NOT NULL "
                                + "AND r.refundProofDeadlineAt < :now "
                                + "AND r.status IN :cancelledStatuses) "
                                + "ORDER BY u.id ASC",
                        User.class)
                .setParameter("reason", UserBlockReason.REFUND_OVERDUE)
                .setParameter("now", now)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getResultList()
                .stream()
                .map(User::getId)
                .toList();
    }

    @Override
    public Map<Long, List<Long>> findOverdueRefundProofReservationIdsByOwnerIds(
            final Collection<Long> ownerUserIds,
            final OffsetDateTime now) {
        if (ownerUserIds == null || ownerUserIds.isEmpty()) {
            return Map.of();
        }
        final List<Reservation> reservations = em.createQuery(
                        "FROM Reservation r "
                                + "JOIN FETCH r.car c "
                                + "JOIN FETCH c.owner "
                                + "WHERE c.owner.id IN :ownerUserIds "
                                + "AND r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.refundProofDeadlineAt IS NOT NULL "
                                + "AND r.refundProofDeadlineAt < :now "
                                + "AND r.status IN :cancelledStatuses "
                                + "ORDER BY c.owner.id ASC, r.refundProofDeadlineAt ASC",
                        Reservation.class)
                .setParameter("ownerUserIds", ownerUserIds)
                .setParameter("now", now)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getResultList();
        final Map<Long, List<Long>> grouped = new HashMap<>();
        for (final Reservation reservation : reservations) {
            grouped.computeIfAbsent(reservation.getCar().getOwnerId(), ignored -> new ArrayList<>())
                    .add(reservation.getId());
        }
        return grouped;
    }
}
