package ar.edu.itba.paw.services.car;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.dto.PublishCarRequest;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarPublishPrerequisitesMissingException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.car.CarWithCover;

import ar.edu.itba.paw.services.user.UserReadinessService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.services.user.UserService;
/** Resolves the catalog model of the car to publish and the admin-vs-owner publishing branch. */
@Service
public class CarPublishingServiceImpl implements CarPublishingService {

    private final CarService carService;
    private final CarBrandService carBrandService;
    private final CarModelService carModelService;
    private final UserService userService;
    private final UserReadinessService userReadinessService;
    private final AdminService adminService;
    private final CarPictureService carPictureService;

    @Autowired
    public CarPublishingServiceImpl(
            final CarService carService,
            final CarBrandService carBrandService,
            final CarModelService carModelService,
            final UserService userService,
            final UserReadinessService userReadinessService,
            final AdminService adminService,
            final CarPictureService carPictureService) {
        this.carService = carService;
        this.carBrandService = carBrandService;
        this.carModelService = carModelService;
        this.userService = userService;
        this.userReadinessService = userReadinessService;
        this.adminService = adminService;
        this.carPictureService = carPictureService;
    }

    @Override
    @Transactional
    public CarWithCover publishCar(final long ownerId, final PublishCarRequest request) {
        // Before the catalog rows: an admin who publishes a pending model approves it, which locks them.
        final User owner = userService.getUserByIdForUpdate(ownerId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        if (!userReadinessService.meetsPublishingPrerequisites(owner)) {
            throw new CarPublishPrerequisitesMissingException();
        }

        final CarModel model = resolveModel(request);
        final boolean pendingCatalogEntry = !model.isValidated() || !model.getBrand().isValidated();

        // Admins skip the pending-validation flow: they're trusted to add catalog entries directly.
        if (pendingCatalogEntry && owner.isAdmin()) {
            adminService.validateCatalogEntry(model.getId(), ownerId);
        }

        final Car car = carService.publishCar(
                ownerId,
                request.getPlate(),
                model.getId(),
                request.getYear(),
                request.getPowertrain(),
                request.getTransmission(),
                request.getDescription(),
                request.getGalleryUploads(),
                request.getInsuranceFilename().orElse(null),
                request.getInsuranceContentType().orElse(null),
                request.getInsuranceBytes());

        final Integer minimumRentalDays = request.getMinimumRentalDays();
        if (minimumRentalDays != null) {
            carService.updateMinimumRentalDays(car.getId(), minimumRentalDays);
        }

        return new CarWithCover(
                car, carPictureService.findCoverPictureIdsByCarIds(List.of(car.getId())).get(car.getId()));
    }

    /** Names not in the catalog yet become a row pending validation. */
    private CarModel resolveModel(final PublishCarRequest request) {
        if (request.getModelId().isPresent()) {
            final long modelId = request.getModelId().get();
            return carModelService.findById(modelId).orElseThrow(() -> new CarModelNotFoundException(modelId));
        }
        final CarBrand brand = carBrandService.findOrCreateUnvalidated(request.getBrand())
                .orElseThrow(() -> new CarValidationException(MessageKeys.CATALOG_BRAND_NOT_FOUND, request.getBrand()));
        return carModelService.findOrCreateUnvalidated(brand.getId(), request.getModel(), request.getType())
                .orElseThrow(() -> new CarValidationException(MessageKeys.CATALOG_MODEL_NOT_FOUND, request.getModel()));
    }
}
