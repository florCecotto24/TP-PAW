package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.Query;
import javax.persistence.TypedQuery;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.persistence.car.CarAvailabilityDao;

@Transactional(readOnly = true)
@Repository
public class CarAvailabilityJpaDao implements CarAvailabilityDao {

    private static final String IS_CURRENT =
            "AND ca.kind = :offeredKind AND " + CarQueries.decidesSomeDay("ca", null) + " ";

    @PersistenceContext
    private EntityManager em;

    private final Clock clock;

    @Autowired
    public CarAvailabilityJpaDao(final Clock clock) {
        this.clock = clock;
    }

    @Override
    public Optional<CarAvailability> findById(final long availabilityId) {
        return Optional.ofNullable(em.find(CarAvailability.class, availabilityId));
    }

    @Override
    public Optional<CarAvailability> findEffectiveForDayByCar(final long carId, final LocalDate day) {
        /*
         * 1+1 query pattern (project rule: no LIMIT/OFFSET on JPQL):
         * - Step 1 (native): filter, order by {@code (created_at DESC, id DESC)} and apply
         *   {@code LIMIT 1} on {@code car_availability} to get the most recent availability
         *   that covers the given day. The WHERE does NOT guarantee uniqueness (multiple
         *   availabilities may overlap the same day; we deliberately want the most recently
         *   created one), so this is a "top 1" pagination case and must use the 1+1 pattern.
         * - Step 2 (JPQL):   hydrate the {@link CarAvailability} entity by id.
         */
        @SuppressWarnings("unchecked")
        final List<Number> ids = em.createNativeQuery(
                        "SELECT la.id FROM car_availability la "
                                + "WHERE la.car_id = :carId "
                                + "AND la.start_date <= :day AND la.end_date >= :day "
                                + "ORDER BY la.created_at DESC, la.id DESC "
                                + "LIMIT 1")
                .setParameter("carId", carId)
                .setParameter("day", day)
                .getResultList();
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        final long availabilityId = ids.get(0).longValue();
        return Optional.ofNullable(em.find(CarAvailability.class, availabilityId));
    }

    @Override
    public List<CarAvailability> findOverlappingRangeByCar(final long carId, final LocalDate from, final LocalDate to) {
        final TypedQuery<CarAvailability> query = em.createQuery(
                        "FROM CarAvailability la LEFT JOIN FETCH la.neighborhood "
                                + "WHERE la.car.id = :carId "
                                + "AND la.startInclusive <= :to AND la.endInclusive >= :from "
                                + "ORDER BY la.createdAt DESC, la.id DESC",
                        CarAvailability.class)
                .setParameter("carId", carId)
                .setParameter("from", from)
                .setParameter("to", to);
        // A query keeps the old values of the rows already loaded, and em.refresh on a row deleted meanwhile
        // dooms the transaction: detach them and read again.
        query.getResultList().forEach(em::detach);
        return query.getResultList();
    }

    @Override
    @Transactional
    public Optional<CarAvailability> update(
            final long availabilityId,
            final LocalDate startInclusive,
            final LocalDate endInclusive,
            final BigDecimal dayPrice,
            final String startPointStreet,
            final String startPointNumber,
            final Long neighborhoodId,
            final LocalTime checkInTime,
            final LocalTime checkOutTime) {
        final Optional<CarAvailability> availability = findById(availabilityId);
        final Neighborhood neighborhoodRef = neighborhoodId == null
                ? null
                : em.getReference(Neighborhood.class, neighborhoodId);
        availability.ifPresent(row -> row.change(startInclusive, endInclusive, dayPrice, startPointStreet,
                startPointNumber, neighborhoodRef, checkInTime, checkOutTime, OffsetDateTime.now(clock)));
        return availability;
    }

    @Override
    @Transactional
    public CarAvailability createFullForCar(
            final long carId,
            final LocalDate startInclusive,
            final LocalDate endInclusive,
            final BigDecimal dayPrice,
            final String startPointStreet,
            final String startPointNumber,
            final Long neighborhoodId,
            final LocalTime checkInTime,
            final LocalTime checkOutTime,
            final CarAvailability.Kind kind) {
        final Car carRef = em.getReference(Car.class, carId);
        final Neighborhood neighborhoodRef = neighborhoodId == null
                ? null
                : em.getReference(Neighborhood.class, neighborhoodId);
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final CarAvailability availability = CarAvailability.builder()
                .car(carRef)
                .startInclusive(startInclusive)
                .endInclusive(endInclusive)
                .dayPrice(dayPrice)
                .startPointStreet(startPointStreet)
                .startPointNumber(startPointNumber)
                .neighborhood(neighborhoodRef)
                .checkInTime(checkInTime)
                .checkOutTime(checkOutTime)
                .kind(kind)
                .createdAt(now)
                .updatedAt(now)
                .build();
        em.persist(availability);
        return availability;
    }

    @Override
    public List<CarAvailability> findByCarId(final long carId) {
        return em.createQuery(
                        "FROM CarAvailability la LEFT JOIN FETCH la.neighborhood "
                                + "JOIN FETCH la.car c LEFT JOIN FETCH c.carModel "
                                + "WHERE c.id = :carId ORDER BY la.startInclusive ASC",
                        CarAvailability.class)
                .setParameter("carId", carId)
                .getResultList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public Page<CarAvailability> findCurrentByCar(
            final long carId, final LocalDate from, final LocalDate until, final int page, final int pageSize) {
        final int safePage = Math.max(0, page);
        final int safePageSize = Math.max(1, pageSize);
        final String where = "WHERE ca.car_id = :carId " + IS_CURRENT
                + (from == null ? "" : "AND ca.end_date >= :from ")
                + (until == null ? "" : "AND ca.start_date <= :until ");
        final Query countQuery = em.createNativeQuery("SELECT COUNT(*) FROM car_availability ca " + where);
        final Query idQuery = em.createNativeQuery(
                        "SELECT ca.id FROM car_availability ca " + where
                                + "ORDER BY ca.start_date ASC, ca.id ASC "
                                + "LIMIT :limit OFFSET :offset")
                .setParameter("limit", safePageSize)
                .setParameter("offset", safePage * safePageSize);
        for (final Query query : List.of(countQuery, idQuery)) {
            query.setParameter("carId", carId).setParameter("offeredKind", CarQueries.KIND_OFFERED);
            if (from != null) {
                query.setParameter("from", from);
            }
            if (until != null) {
                query.setParameter("until", until);
            }
        }
        final long total = ((Number) countQuery.getSingleResult()).longValue();
        final List<Long> ids = ((List<Number>) idQuery.getResultList()).stream()
                .map(Number::longValue)
                .collect(Collectors.toList());
        if (ids.isEmpty()) {
            return new Page<>(List.of(), safePage, safePageSize, total);
        }
        final List<CarAvailability> rows = em.createQuery(
                        "FROM CarAvailability la LEFT JOIN FETCH la.neighborhood WHERE la.id IN :ids "
                                + "ORDER BY la.startInclusive ASC, la.id ASC",
                        CarAvailability.class)
                .setParameter("ids", ids)
                .getResultList();
        return new Page<>(rows, safePage, safePageSize, total);
    }

    @Override
    public Optional<CarAvailability> findCurrentById(final long carId, final long availabilityId) {
        final boolean current = !em.createNativeQuery(
                        "SELECT ca.id FROM car_availability ca WHERE ca.id = :id AND ca.car_id = :carId " + IS_CURRENT)
                .setParameter("id", availabilityId)
                .setParameter("carId", carId)
                .setParameter("offeredKind", CarQueries.KIND_OFFERED)
                .getResultList()
                .isEmpty();
        return current ? findById(availabilityId) : Optional.empty();
    }

    @Override
    public Optional<CarAvailability> reloadCurrentById(final long carId, final long availabilityId) {
        final Optional<CarAvailability> current = findCurrentById(carId, availabilityId);
        current.ifPresent(em::refresh);
        return current;
    }

    @Override
    @Transactional
    public void delete(final long availabilityId) {
        findById(availabilityId).ifPresent(em::remove);
    }

    @Override
    public List<CarAvailability> findByCarIdsEndingOnOrAfter(final Collection<Long> carIds, final LocalDate minEndDate) {
        if (carIds == null || carIds.isEmpty()) {
            return Collections.emptyList();
        }
        final StringBuilder jpql = new StringBuilder(
                "FROM CarAvailability la LEFT JOIN FETCH la.neighborhood "
                        + "JOIN FETCH la.car c LEFT JOIN FETCH c.carModel WHERE c.id IN :carIds");
        if (minEndDate != null) {
            jpql.append(" AND la.endInclusive >= :minEndDate");
        }
        final var query = em.createQuery(jpql.toString(), CarAvailability.class)
                .setParameter("carIds", carIds);
        if (minEndDate != null) {
            query.setParameter("minEndDate", minEndDate);
        }
        return query.getResultList();
    }

    @Override
    public Map<Long, BigDecimal> findMinOfferedDayPriceByCarIds(final Collection<Long> carIds) {
        if (carIds == null || carIds.isEmpty()) {
            return Map.of();
        }
        @SuppressWarnings("unchecked")
        final List<Object[]> rows = em.createNativeQuery(
                        "SELECT la.car_id, MIN(la.day_price) FROM car_availability la "
                                + "WHERE la.car_id IN (:carIds) AND la.kind = '" + CarQueries.KIND_OFFERED + "' "
                                + "AND " + CarQueries.decidesSomeDay("la", "today") + " "
                                + "GROUP BY la.car_id")
                .setParameter("carIds", carIds)
                .setParameter("today", LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE)))
                .getResultList();
        final Map<Long, BigDecimal> result = new HashMap<>();
        for (final Object[] row : rows) {
            final long carId = ((Number) row[0]).longValue();
            result.put(carId, CarQueries.toBigDecimal(row[1]));
        }
        return result;
    }
}
