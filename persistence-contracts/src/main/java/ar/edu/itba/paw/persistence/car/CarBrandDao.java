package ar.edu.itba.paw.persistence.car;

import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.dto.Page;

/**
 * Read/write catalog of vehicle brands. Validated brands surface first in pickers; unvalidated brands are
 * those created by the publish-car "Other" flow and are kept until reviewed by an admin.
 */
public interface CarBrandDao {

    /**
     * SQL-paginated brand listing for {@code GET /brands}: {@code validated=null} brings the
     * validated ones first and then the pending ones, each group alphabetical; {@code true}/{@code false}
     * keep only those, alphabetical. {@code withPendingModels} keeps only the brands that have a pending model. Counts
     * via {@code SELECT COUNT} rather than sizing an already-loaded list.
     */
    Page<CarBrand> findPage(Boolean validated, boolean withPendingModels, int page, int pageSize);

    /** Single brand by id when present. */
    Optional<CarBrand> findById(long brandId);

    /**
     * The brand, its row locked ({@code SELECT ... FOR UPDATE}) until the transaction ends and read again from the
     * database even when it was already loaded. Empty when it does not exist, or was deleted while waiting for it.
     */
    Optional<CarBrand> findByIdForUpdate(long brandId);

    /** Case-insensitive name lookup for de-duplication when creating "Other" brands. */
    Optional<CarBrand> findByNameIgnoreCase(String name);

    /** Inserts a new brand with the given validation flag. */
    CarBrand create(String name, boolean validated);

    /** Removes a brand row by id; cascades to car_models via FK. */
    void deleteById(long brandId);
}
