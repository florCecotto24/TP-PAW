package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.CarCard;

import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.bindParams;

/**
 * Turns a page of car ids (already filtered, ordered and paginated in SQL) into {@link CarCard}s: one
 * {@code JOIN FETCH} for the catalog labels and one batch lookup of the cover pictures, so a page costs at most
 * three queries whatever its size. Shared by the owner's cards ({@link CarJpaDao}) and the public search
 * ({@link CarSearchJpaDao}).
 */
@Component
class CarCardAssembler {

    @PersistenceContext
    private EntityManager em;

    /** Cover pictures belong to {@code CarPicture}, so their query is that DAO's. */
    private final CarPictureDao carPictureDao;

    @Autowired
    CarCardAssembler(final CarPictureDao carPictureDao) {
        this.carPictureDao = carPictureDao;
    }
    List<CarCard> assemble(
            final List<Long> orderedCarIds, final Map<Long, BigDecimal> priceById) {
        return assemble(orderedCarIds, priceById, null);
    }
    List<CarCard> assemble(
            final List<Long> orderedCarIds,
            final Map<Long, BigDecimal> priceById,
            final Long knownOwnerId) {
        final String ownerFetch = knownOwnerId == null ? " JOIN FETCH c.owner" : "";
        final List<Car> cars = bindParams(em.createQuery(
                "FROM Car c LEFT JOIN FETCH c.carModel m LEFT JOIN FETCH m.brand"
                        + ownerFetch
                        + " WHERE c.id IN :ids",
                Car.class), Map.of("ids", orderedCarIds)).getResultList();
        final Map<Long, Car> byId = cars.stream()
                .collect(Collectors.toMap(Car::getId, Function.identity(), (a, b) -> a));
        final Map<Long, Long> imageByCar = loadCoverPictureIdByCarIds(orderedCarIds);
        return orderedCarIds.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .map(c -> CarCard.builder()
                        .carId(c.getId())
                        .brand(c.getBrand())
                        .model(c.getModel())
                        .coverPictureId(imageByCar.getOrDefault(c.getId(), 0L))
                        .dayPrice(priceById.get(c.getId()))
                        .status(c.getStatus())
                        .ratingAvg(c.getRatingAvg().orElse(null))
                        .modelPendingValidation(c.isModelPendingValidation())
                        .minimumRentalDays(c.getMinimumRentalDays())
                        .year(c.getYear().orElse(null))
                        .ownerId(knownOwnerId != null ? knownOwnerId : c.getOwnerId())
                        .build())
                .collect(Collectors.toList());
    }
    private Map<Long, Long> loadCoverPictureIdByCarIds(final Collection<Long> carIds) {
        return carPictureDao.findCoverPictureIdsByCarIds(carIds);
    }
}
