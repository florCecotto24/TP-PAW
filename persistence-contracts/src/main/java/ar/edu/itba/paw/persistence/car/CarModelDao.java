package ar.edu.itba.paw.persistence.car;

import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.dto.Page;

/**
 * Read/write catalog of vehicle models. Models are scoped to a brand and locked to a body type, mirroring
 * {@link ar.edu.itba.paw.models.domain.car.Car.Type}. Models created by the publish-car "Other" flow are kept
 * with {@code validated = false}.
 */
public interface CarModelDao {

    /** All models for a brand, ordered with validated first then alphabetical name. */
    List<CarModel> findByBrandIdOrdered(long brandId);

    /** Single model by id when present. */
    Optional<CarModel> findById(long modelId);

    /**
     * The model, its row locked ({@code SELECT ... FOR UPDATE}) until the transaction ends and read again from the
     * database even when it was already loaded. Empty when it does not exist, or was deleted while waiting for it.
     */
    Optional<CarModel> findByIdForUpdate(long modelId);

    /** Case-insensitive lookup scoped to a brand for de-duplication when creating "Other" models. */
    Optional<CarModel> findByBrandIdAndNameIgnoreCase(long brandId, String name);

    /** Inserts a new model under the given brand with the given validation flag and body type. */
    CarModel create(long brandId, String name, boolean validated, Car.Type type);

    /**
     * SQL-paginated validated or pending models, of one brand or of every brand when {@code brandId} is null,
     * ordered by brand id, then name, with each model's brand loaded.
     */
    Page<CarModel> findPage(Long brandId, boolean validated, int page, int pageSize);

    /** Removes a model row by id. */
    void deleteById(long modelId);

    /** Returns the number of models (validated or not) belonging to the given brand. */
    int countByBrandId(long brandId);
}
