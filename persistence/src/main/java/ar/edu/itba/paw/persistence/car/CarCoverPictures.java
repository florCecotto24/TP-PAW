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
        // The display order is unique within a car, so the database returns one row per car, not its whole gallery.
        final List<Object[]> rows = em.createQuery(
                        "SELECT cp.car.id, cp.id FROM CarPicture cp "
                                + "WHERE cp.car.id IN :carIds AND cp.image IS NOT NULL "
                                + "AND cp.displayOrder = (SELECT MIN(other.displayOrder) FROM CarPicture other "
                                + "WHERE other.car.id = cp.car.id AND other.image IS NOT NULL)",
                        Object[].class)
                .setParameter("carIds", carIds)
                .getResultList();
        final Map<Long, Long> coverByCar = new HashMap<>();
        for (final Object[] row : rows) {
            coverByCar.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return coverByCar;
    }
}
