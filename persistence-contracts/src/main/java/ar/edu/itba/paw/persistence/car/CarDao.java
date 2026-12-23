package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;

/** JPA-backed access to {@code cars}: the rows, their status and locks, and the owner's cards. */
public interface CarDao {
    /** Creates a car linked to the given catalog model. {@code year} is optional. */
    Car createCar(long ownerId, String plate, long carModelId, Integer year,
                  Car.Powertrain powertrain, Car.Transmission transmission);

    boolean existsByOwnerAndPlate(long ownerId, String plate);

    Optional<Car> getCarById(final long id);

    /**
     * Loads the car and locks its row ({@code SELECT ... FOR UPDATE}) until the transaction ends, re-reading
     * it from the database: with open-entity-manager-in-view the entity may already be in memory with stale
     * values. Call it before reading a file id that is about to be replaced, so concurrent replacements run
     * one after the other and none of them leaves an orphaned file.
     */
    Optional<Car> getCarByIdForUpdate(long id);

    /**
     * Serializes reservation creates/edits for one car ({@code SELECT FOR UPDATE} on the car row).
     * Call before overlap checks so check-and-insert cannot race across concurrent riders.
     */
    void lockForReservationWrite(long carId);

    /** One page of the cards of the owner's cars, filtered and ordered as asked. */
    Page<CarCard> getOwnerCarCards(OwnerCarSearchCriteria criteria);

    /** The cards of the given cars, in that order and whatever their status; an id without a car is left out. */
    List<CarCard> findCarCards(List<Long> carIds);

    /** Whether the owner has a car, in any status, of that catalog model. */
    boolean existsByOwnerAndModel(long ownerId, long modelId);

    /** Whether the owner has a car, in any status, of some model of that brand. */
    boolean existsByOwnerAndBrand(long ownerId, long brandId);

    /** Updates a car's lifecycle status via dirty-checking (load + mutate). */
    void setCarStatus(long carId, Car.Status newStatus);

    /** Attaches an insurance file to the car (load + mutate). The file is assumed already valid. */
    void updateInsuranceDocument(long carId, long insuranceFileId);

    /** Detaches the insurance file from the car (sets FK to null). */
    void clearInsuranceDocument(long carId);

    /** All cars for the owner whose status is one of {@code statuses}. */
    List<Car> findCarsByOwnerAndStatuses(long ownerId, Collection<Car.Status> statuses);

    /**
     * Up to {@code limit} car ids with the given status and {@code id > afterId} (use {@code null}
     * or {@code 0} to start), ordered by id ascending — keyset paging for scheduled sweeps.
     */
    List<Long> findCarIdsByStatusAfter(Car.Status status, Long afterId, int limit);

    /** Admin-only: paginated catalog filtered by {@code statuses} (empty means every status). */
    Page<Car> findAllCarsPaginated(Collection<Car.Status> statuses, int page, int pageSize);

    /**
     * All cars whose catalog model id is one of {@code modelIds}, by ascending id: the order to lock them in. Each
     * comes with its owner, which stays loaded when {@link #getCarByIdForUpdate} re-reads the car in the same
     * transaction: mailing the owners afterwards costs no query per car, only the lock of each row.
     */
    List<Car> findCarsByModelIds(Collection<Long> modelIds);

    /**
     * Atomically transitions a car from {@code expected} to {@code newStatus} only when its current
     * status matches {@code expected}. Returns {@code true} when the row was updated.
     */
    boolean updateCarStatusIfCurrent(long carId, Car.Status newStatus, Car.Status expected);

    /** Links the car to a catalog model, flushing: a model deleted meanwhile fails here and not at commit. */
    void updateModel(long carId, long modelId);

    /** Updates the minimum rental days for a car via dirty-checking (load + mutate). */
    void updateMinimumRentalDays(long carId, int days);

    /** Persists the car's average rating with its row locked; {@code null} clears the value. */
    void updateRatingAvg(long carId, BigDecimal average);
}
