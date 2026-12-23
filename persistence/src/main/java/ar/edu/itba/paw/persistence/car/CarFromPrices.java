package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;

import ar.edu.itba.paw.persistence.support.NativeRows;

/**
 * The "from" price of each car (its lowest day price still on offer), one query for a whole page of cars. The DAOs
 * that build car cards ask it here, in their own transaction, instead of through another DAO.
 */
final class CarFromPrices {

    private CarFromPrices() {
    }

    /**
     * Price by car id. Only the offered rows that decide some day from {@code today} on count
     * ({@link CarQueries#fromPrices}); a car without one is left out.
     */
    static Map<Long, BigDecimal> byCarIds(
            final EntityManager em, final Collection<Long> carIds, final LocalDate today) {
        if (carIds == null || carIds.isEmpty()) {
            return Map.of();
        }
        final List<Object[]> rows = NativeRows.of(em.createNativeQuery(
                        "SELECT from_price.car_id, from_price.min_price FROM " + CarQueries.fromPrices("today")
                                + " from_price WHERE from_price.car_id IN (:carIds)")
                .setParameter("today", today)
                .setParameter("carIds", carIds));
        final Map<Long, BigDecimal> priceByCar = new HashMap<>();
        for (final Object[] row : rows) {
            priceByCar.put(((Number) row[0]).longValue(), CarQueries.toBigDecimal(row[1]));
        }
        return priceByCar;
    }
}
