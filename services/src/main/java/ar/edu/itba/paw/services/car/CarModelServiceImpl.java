package ar.edu.itba.paw.services.car;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelConflictException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.car.CarModelDao;

/** Catalog reads via {@link CarModelDao}; "Other" creation is normalized here before delegating. */
@Service
public class CarModelServiceImpl implements CarModelService {

    private final CarModelDao carModelDao;
    private final CarBrandService carBrandService;

    @Autowired
    public CarModelServiceImpl(final CarModelDao carModelDao, final CarBrandService carBrandService) {
        this.carModelDao = carModelDao;
        this.carBrandService = carBrandService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarModel> findByBrandIdOrdered(final long brandId) {
        return carModelDao.findByBrandIdOrdered(brandId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarModel> findPage(
            final long brandId, final boolean validated, final int page, final int pageSize) {
        return carModelDao.findPage(brandId, validated, page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarModel> findById(final long modelId) {
        return carModelDao.findById(modelId);
    }

    @Override
    @Transactional
    public Optional<CarModel> findOrCreateUnvalidated(final long brandId, final String rawName, final Car.Type type) {
        if (rawName == null) {
            return Optional.empty();
        }
        final String normalized = rawName.trim();
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        final Optional<CarModel> existing = carModelDao.findByBrandIdAndNameIgnoreCase(brandId, normalized);
        if (existing.isPresent()) {
            // When the user picks an existing catalog model, the publish form does not ask for {@code type}
            // (the body type is already stored on car_models). Reuse the existing row regardless of {@code type}.
            return existing;
        }
        // Creating a brand-new car_models row requires the body type; without it the model is unresolvable.
        if (type == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(carModelDao.create(brandId, normalized, false, type));
        } catch (final DataIntegrityViolationException ex) {
            // Concurrent publish created the same model name under this brand (V45 unique). The transaction is
            // aborted, so it cannot be read back here: answer 409 and the client retries.
            throw CarModelConflictException.wrapping(ex);
        }
    }

    @Override
    @Transactional
    public Optional<CarModel> createUnvalidated(final long brandId, final String rawName, final Car.Type type) {
        if (rawName == null) {
            return Optional.empty();
        }
        final String normalized = rawName.trim();
        if (normalized.isEmpty() || type == null) {
            return Optional.empty();
        }
        if (carBrandService.findById(brandId).isEmpty()) {
            throw new CarBrandNotFoundException(brandId);
        }
        final Optional<CarModel> existing = carModelDao.findByBrandIdAndNameIgnoreCase(brandId, normalized);
        if (existing.isPresent()) {
            throw new CarModelConflictException();
        }
        try {
            return Optional.of(carModelDao.create(brandId, normalized, false, type));
        } catch (final DataIntegrityViolationException ex) {
            // Concurrent POST with the same name under this brand passed the check above; same 409.
            throw CarModelConflictException.wrapping(ex);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public int countByBrandId(final long brandId) {
        return carModelDao.countByBrandId(brandId);
    }

    @Override
    @Transactional
    public Optional<CarModel> findByIdForUpdate(final long modelId) {
        return carModelDao.findByIdForUpdate(modelId);
    }

    @Override
    @Transactional
    public CarModel markAsValidated(final long modelId) {
        final CarModel model = carModelDao.findById(modelId)
                .orElseThrow(() -> new CarModelNotFoundException(modelId));
        model.setValidated(true);
        return model;
    }

    @Override
    @Transactional
    public void deleteById(final long modelId) {
        carModelDao.deleteById(modelId);
    }
}
