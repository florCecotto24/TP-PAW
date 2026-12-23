package ar.edu.itba.paw.webapp.support;

import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.dto.car.CarPatchCommand;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CarPrivateDto;
import ar.edu.itba.paw.webapp.form.car.CarPatchForm;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Translates {@code PATCH /cars/{id}} into one {@link CarService#patchCar} call and answers the updated car.
 * Who may patch the car is the {@code @PreAuthorize} of {@code CarController}; the status rules and the order
 * live in the service.
 */
@Component
public final class CarPatchSupport {

    private final CarService carService;
    private final ModelCatalogSupport modelCatalogSupport;

    @Autowired
    public CarPatchSupport(final CarService carService, final ModelCatalogSupport modelCatalogSupport) {
        this.carService = carService;
        this.modelCatalogSupport = modelCatalogSupport;
    }

    public Response apply(
            final long carId,
            final CarPatchForm patch,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        final CarPatchCommand command = CarPatchCommand.builder()
                .modelId(modelCatalogSupport.optionalModelId(patch.getModelUri()))
                .status(patch.getStatus() == null ? null : CarRestEnums.parseStatus(patch.getStatus()))
                .description(patch.getDescription())
                .minimumRentalDays(patch.getMinimumRentalDays())
                .build();
        final CarWithCover patched = carService.patchCar(carId, command, viewer.getUserId());
        return Response.ok(CarPrivateDto.from(patched.car(), patched.coverPictureId(), uriInfo))
                .type(VndMediaType.CAR_PRIVATE_V1_JSON)
                .build();
    }
}
