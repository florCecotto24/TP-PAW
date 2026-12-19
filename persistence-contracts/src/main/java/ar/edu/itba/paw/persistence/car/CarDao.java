package ar.edu.itba.paw.persistence.car;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;

/** JPA-backed access to {@code cars} and catalogue queries joined to active listings. */
public interface CarDao {
    /** Creates a car linked to the given catalog model. The {@code model_id} FK is set; legacy
     *  {@code brand}/{@code model} columns are no longer written. {@code year} is optional. */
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

    /** All cars for the owner (LEFT JOIN to non-finished listings), with the same filters as the owner listing grid. */
    Page<CarCard> getOwnerCarCards(OwnerCarSearchCriteria criteria);

    /** Updates a car's lifecycle status via dirty-checking (load + mutate). */
    void setCarStatus(long carId, Car.Status newStatus);

    /** Attaches an insurance file to the car (load + mutate). The file is assumed already valid. */
    void updateInsuranceDocument(long carId, long insuranceFileId);

    /** Detaches the insurance file from the car (sets FK to null). */
    void clearInsuranceDocument(long carId);

    /**
     * Returns at most {@code limit} active cars with the same type/powertrain/transmission as the reference car,
     * excluding the reference car and optionally the owner.
     */
    List<CarCard> findSimilarCarCards(long carId, int limit, LocalDate browseWallDate, Long excludeOwnerUserId);

    /** All cars for the owner whose status is one of {@code statuses}. */
    List<Car> findCarsByOwnerAndStatuses(long ownerId, Collection<Car.Status> statuses);

    /** All cars whose status equals {@code status}. */
    List<Car> findCarsByStatus(Car.Status status);

    /**
     * Up to {@code limit} car ids with the given status and {@code id > afterId} (use {@code null}
     * or {@code 0} to start), ordered by id ascending — keyset paging for scheduled sweeps.
     */
    List<Long> findCarIdsByStatusAfter(Car.Status status, Long afterId, int limit);

    /** Admin-only: paginated catalog filtered by {@code statuses} (empty means every status). */
    Page<Car> findAllCarsPaginated(Collection<Car.Status> statuses, int page, int pageSize);

    /** All cars whose catalog model id equals {@code modelId}. */
    List<Car> findCarsByModelId(long modelId);

    /**
     * Atomically transitions a car from {@code expected} to {@code newStatus} only when its current
     * status matches {@code expected}. Returns {@code true} when the row was updated.
     */
    boolean updateCarStatusIfCurrent(long carId, Car.Status newStatus, Car.Status expected);

    /**
     * Public browse: page of cheapest cars. Pagination (offset/limit) and total count are computed
     * inside the DAO so callers do not have to compose them.
     */
    Page<CarCard> getCheapestCarCards(int page, int pageSize, LocalDate browseWallDate, Long excludeOwnerUserId);

    /**
     * Public browse: page of most-recent cars. Pagination (offset/limit) and total count are computed
     * inside the DAO so callers do not have to compose them.
     */
    Page<CarCard> getMostRecentCarCards(int page, int pageSize, LocalDate browseWallDate, Long excludeOwnerUserId);

    /** Public car-card search across {@code cars} joined with {@code car_availability}. */
    Page<CarCard> searchCarCards(CarSearchCriteria criteria);

    /**
     * Min, max, average and count of per-car minimum {@code day_price} values from active cars with
     * validated catalog brand/model and at least one {@code car_availability} row (kind = 'offered').
     * Each car contributes one price ({@code MIN(day_price)} across its offered segments), matching browse-card
     * pricing. {@code excludeCarId} omits one car when editing (typically the current one).
     */
    Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            String brand, String model, Long excludeCarId);

    /**
     * Batched variant of {@link #findActiveDayPriceMarketInsightByBrandAndModel}: one row per
     * eligible active car (same brand/model, catalog validated, owner not blocked, at least one
     * {@code offered} availability) across every {@code (brands.get(i), models.get(i))} pair, in a
     * single round trip. Callers group by brand/model and aggregate min/max/average per card,
     * excluding that card's own sample, instead of issuing one query per card. Parallel lists (rather
     * than a list of pairs) so callers/tests can pass and match plain {@code List<String>} literals.
     */
    List<CarModelPriceSample> findActiveDayPricesForBrandModelPairs(List<String> brands, List<String> models);

    /** Updates the minimum rental days for a car via dirty-checking (load + mutate). */
    void updateMinimumRentalDays(long carId, int days);

    /** Persists the car's average rating with its row locked; {@code null} clears the value. */
    void updateRatingAvg(long carId, java.math.BigDecimal average);
}
