package ar.edu.itba.paw.services.car;

import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.dto.Page;

/**
 * Catalog operations for vehicle models. A model belongs to a {@link ar.edu.itba.paw.models.domain.car.CarBrand}
 * and is locked to a body {@link Car.Type}. Lookup methods are normalized (trim, case-insensitive) here so
 * DAOs only execute parametrized queries.
 */
public interface CarModelService {

    /** All models for a brand, validated-first then alphabetical. */
    List<CarModel> findByBrandIdOrdered(long brandId);

    /** Paginated validated or pending models, of one brand or of every brand when {@code brandId} is null. */
    Page<CarModel> findPage(Long brandId, boolean validated, int page, int pageSize);

    /** Catalog row by id when present. */
    Optional<CarModel> findById(long modelId);

    /**
     * Returns the existing model with {@code name} (case-insensitive) for the brand, or creates a new one
     * with {@code validated = false} and the given body {@code type} if no match exists. Empty/blank name
     * returns {@link Optional#empty()}. Used by publish flows that intentionally reuse catalog rows.
     *
     * @throws ar.edu.itba.paw.exception.car.CarModelConflictException when a concurrent request creates
     *     the same model first (409; retrying finds it).
     */
    Optional<CarModel> findOrCreateUnvalidated(long brandId, String rawName, Car.Type type);

    /**
     * Creates a new unvalidated model for the brand. Empty/blank name or null {@code type} returns
     * {@link Optional#empty()}.
     *
     * @throws ar.edu.itba.paw.exception.car.CarBrandNotFoundException when the brand does not exist
     * @throws ar.edu.itba.paw.exception.car.CarModelConflictException when a model with the same name exists
     */
    Optional<CarModel> createUnvalidated(long brandId, String rawName, Car.Type type);

    // -----------------------------------------------------------------------------------------------------------
    // Admin-orchestrated operations on model rows.
    //
    // These methods exist so that {@link AdminService} can mutate model state without bypassing the layering rule
    // "each service may only call its own DAO". The calling {@link AdminService} owns the surrounding flow
    // (cascading car-row cleanup, notification emails, etc.).
    // -----------------------------------------------------------------------------------------------------------

    /** Number of models attached to a brand. Used by admin reject-catalog flow to decide whether the brand
     *  should also be removed. */
    int countByBrandId(long brandId);

    /**
     * Admin-only: the row read under its lock, held until the transaction ends. To lock both, the brand goes before
     * its models. Empty when it does not exist.
     */
    Optional<CarModel> findByIdForUpdate(long modelId);

    /**
     * Admin-only: sets {@code validated = true} on the model row.
     *
     * @return the approved model
     * @throws ar.edu.itba.paw.exception.car.CarModelNotFoundException when the model does not exist
     */
    CarModel markAsValidated(long modelId);

    /** Admin-only: removes the model. The caller is responsible for breaking dangling references on car rows. */
    void deleteById(long modelId);
}
