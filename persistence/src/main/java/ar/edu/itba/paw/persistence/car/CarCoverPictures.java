package ar.edu.itba.paw.persistence.car;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;

/**
 * The cover picture of each car (its picture with the lowest display order), one query for a whole page of
 * cars. The DAOs that build car cards ask it here, in their own transaction, instead of through another DAO.
 */
public final class CarCoverPictures {

    private CarCoverPictures() {
    }

    /** Picture id by car id; a car without pictures is left out. Reads ids only, never the image bytes. */
    public static Map<Long, Long> byCarIds(final EntityManager em, final Collection<Long> carIds) {
        if (carIds == null || carIds.isEmpty()) {
            return Map.of();
        }
        final List<Object[]> rows = em.createQuery(
                        "SELECT cp.car.id, cp.id FROM CarPicture cp "
                                + "WHERE cp.car.id IN :carIds AND cp.image IS NOT NULL "
                                + "ORDER BY cp.car.id ASC, cp.displayOrder ASC",
                        Object[].class)
                .setParameter("carIds", carIds)
                .getResultList();
        final Map<Long, Long> coverByCar = new HashMap<>();
        for (final Object[] row : rows) {
            // The first row of each car has its lowest display order.
            coverByCar.putIfAbsent(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return coverByCar;
    }
}
