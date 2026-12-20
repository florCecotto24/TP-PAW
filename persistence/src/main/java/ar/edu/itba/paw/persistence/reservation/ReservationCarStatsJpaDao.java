package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.util.time.BillableDays;

@Transactional(readOnly = true)
@Repository
public class ReservationCarStatsJpaDao implements ReservationCarStatsDao {

    @PersistenceContext
    private EntityManager em;

    @Override
    public Map<String, Long> countCarReservationsByStatus(final long ownerId, final long carId) {
        final List<Object[]> rows = em.createQuery(
                        "SELECT r.status, COUNT(r) FROM Reservation r "
                                + "WHERE r.car.id = :carId AND r.car.owner.id = :ownerId "
                                + "GROUP BY r.status",
                        Object[].class)
                .setParameter("ownerId", ownerId)
                .setParameter("carId", carId)
                .getResultList();
        final Map<String, Long> result = new LinkedHashMap<>();
        for (final Object[] row : rows) {
            final Reservation.Status status = (Reservation.Status) row[0];
            result.put(status.name().toLowerCase(Locale.ROOT), ((Number) row[1]).longValue());
        }
        return result;
    }

    @Override
    public BigDecimal sumCarRevenueByStatuses(
            final long ownerId, final long carId, final Collection<String> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return BigDecimal.ZERO;
        }
        final List<Reservation.Status> statusEnums = new ArrayList<>(statuses.size());
        for (final String s : statuses) {
            statusEnums.add(Reservation.Status.valueOf(s.toUpperCase(Locale.ROOT)));
        }
        final Object result = em.createQuery(
                        "SELECT COALESCE(SUM(r.totalPrice), 0) FROM Reservation r "
                                + "WHERE r.car.id = :carId AND r.car.owner.id = :ownerId "
                                + "AND r.status IN :statuses")
                .setParameter("ownerId", ownerId)
                .setParameter("carId", carId)
                .setParameter("statuses", statusEnums)
                .getSingleResult();
        if (result == null) {
            return BigDecimal.ZERO;
        }
        if (result instanceof BigDecimal) {
            return (BigDecimal) result;
        }
        if (result instanceof Number) {
            return BigDecimal.valueOf(((Number) result).doubleValue());
        }
        return new BigDecimal(result.toString());
    }

    @Override
    public long countCarReservationsCreatedBetween(
            final long ownerId, final long carId, final OffsetDateTime from, final OffsetDateTime until) {
        final Number count = (Number) em.createQuery(
                        "SELECT COUNT(r) FROM Reservation r "
                                + "WHERE r.car.owner.id = :ownerId AND r.car.id = :carId "
                                + "AND r.createdAt >= :from AND r.createdAt < :until")
                .setParameter("ownerId", ownerId)
                .setParameter("carId", carId)
                .setParameter("from", from)
                .setParameter("until", until)
                .getSingleResult();
        return count != null ? count.longValue() : 0L;
    }

    @Override
    public Optional<OffsetDateTime> findCarNextActiveReservationDate(
            final long ownerId, final long carId, final OffsetDateTime after) {
        /*
         * 1+1 query pattern (project rule: no LIMIT/OFFSET on JPQL):
         * - Step 1 (native): filter, order by {@code start_date ASC} and apply {@code LIMIT 1} on
         *   the {@code reservations} table to obtain the top-1 reservation id for the window. The
         *   WHERE clause does NOT guarantee uniqueness (status IN + start_date > :after can match
         *   multiple rows), so this is a "top 1" pagination case and must use the 1+1 pattern.
         * - Step 2 (JPQL):   hydrate only the {@code startDate} scalar field of the chosen
         *   reservation. No JOIN FETCH needed because the consumer reads a single scalar value.
         */
        @SuppressWarnings("unchecked")
        final List<Number> ids = em.createNativeQuery(
                        "SELECT r.id FROM reservations r "
                                + "JOIN cars c ON c.id = r.car_id "
                                + "WHERE c.owner_id = :ownerId AND r.car_id = :carId "
                                + "AND r.status IN (:statuses) AND r.start_date > :after "
                                + "ORDER BY r.start_date ASC "
                                + "LIMIT 1")
                .setParameter("ownerId", ownerId)
                .setParameter("carId", carId)
                .setParameter("statuses", Arrays.asList(
                        Reservation.Status.ACCEPTED.name().toLowerCase(Locale.ROOT),
                        Reservation.Status.STARTED.name().toLowerCase(Locale.ROOT)))
                .setParameter("after", after)
                .getResultList();
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        final long reservationId = ids.get(0).longValue();
        return em.createQuery(
                        "SELECT r.startDate FROM Reservation r WHERE r.id = :id",
                        OffsetDateTime.class)
                .setParameter("id", reservationId)
                .getResultList().stream().findFirst();
    }

    @Override
    public List<OffsetDateTime[]> findCarFinishedReservationBounds(final long ownerId, final long carId) {
        final List<Object[]> rows = em.createQuery(
                        "SELECT r.startDate, r.endDate FROM Reservation r "
                                + "WHERE r.car.owner.id = :ownerId AND r.car.id = :carId "
                                + "AND r.status = :status",
                        Object[].class)
                .setParameter("ownerId", ownerId)
                .setParameter("carId", carId)
                .setParameter("status", Reservation.Status.FINISHED)
                .getResultList();
        return rows.stream()
                .map(row -> new OffsetDateTime[] {(OffsetDateTime) row[0], (OffsetDateTime) row[1]})
                .toList();
    }

    @Override
    public long sumCarFinishedBillableDays(final long ownerId, final long carId) {
        long total = 0L;
        for (final OffsetDateTime[] bounds : findCarFinishedReservationBounds(ownerId, carId)) {
            total += BillableDays.between(bounds[0], bounds[1]);
        }
        return total;
    }
}
