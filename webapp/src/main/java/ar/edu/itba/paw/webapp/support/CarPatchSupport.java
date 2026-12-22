package ar.edu.itba.paw.webapp.support;

import java.util.List;

import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.CarPatchCommand;
import ar.edu.itba.paw.services.car.CarPictureService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CarPrivateDto;
import ar.edu.itba.paw.webapp.form.car.CarPatchForm;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.util.ModelUriSupport;

/**
 * Translates {@code PATCH /cars/{id}} into one {@link CarService#patchCar} call and answers the updated car.
 * Who may patch the car is the {@code @PreAuthorize} of {@code CarController}; the status rules and the order
 * live in the service.
 */
@Component
public final class CarPatchSupport {

    private final CarService carService;
    private final CarPictureService carPictureService;

    @Autowired
    public CarPatchSupport(final CarService carService, final CarPictureService carPictureService) {
        this.carService = carService;
        this.carPictureService = carPictureService;
    }

    public Response apply(
            final long carId,
            final CarPatchForm patch,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        final CarPatchCommand command = CarPatchCommand.builder()
                .modelId(patch.getModelUri() == null ? null : ModelUriSupport.parseModelId(patch.getModelUri()))
                .status(patch.getStatus() == null ? null : CarRestEnums.parseStatus(patch.getStatus()))
                .description(patch.getDescription())
                .minimumRentalDays(patch.getMinimumRentalDays())
                .build();
        carService.patchCar(carId, command, viewer.getUserId());

        final Car updated = carService.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        return Response.ok(CarPrivateDto.from(updated, carPictureService.findCoverPictureIdsByCarIds(List.of(updated.getId())).get(updated.getId()), uriInfo))
                .type(VndMediaType.CAR_PRIVATE_V1_JSON)
                .build();
    }
}
