package ar.edu.itba.paw.webapp.support;

import java.util.List;

import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.services.car.CarPictureService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CarDto;
import ar.edu.itba.paw.webapp.dto.rest.CarPrivateDto;
import ar.edu.itba.paw.webapp.dto.rest.CarSummaryDto;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Item-level HTTP orchestration for cars ({@code GET /cars/{id}}, {@code DELETE /cars/{id}}).
 * ACL predicates stay on {@link CarResourceAccess}; no domain rules live here.
 */
@Component
public final class CarItemSupport {

    private static final String ACCESS_DENIED_MESSAGE = "You do not have permission to perform this action.";

    private final CarService carService;
    private final CarResourceAccess carResourceAccess;
    private final CarPictureService carPictureService;

    @Autowired
    public CarItemSupport(
            final CarService carService,
            final CarResourceAccess carResourceAccess,
            final CarPictureService carPictureService) {
        this.carService = carService;
        this.carResourceAccess = carResourceAccess;
        this.carPictureService = carPictureService;
    }

    public Response get(
            final long carId, final RydenUserDetails viewer, final Request request, final UriInfo uriInfo) {
        final Car car = carResourceAccess.requireViewableCar(carId, viewer);
        final Long coverPictureId = coverPictureId(carId);
        return ConditionalJsonResponses.okOrNotModified(
                request,
                CarRepresentationVersions.etagValue(car, CarRepresentationVersions.DETAIL, coverPictureId),
                VndMediaType.CAR_V1_JSON,
                () -> CarDto.from(car, coverPictureId, uriInfo));
    }

    /** The detail with the plate, only for the owner and admins. */
    public Response getPrivate(
            final long carId, final RydenUserDetails viewer, final Request request, final UriInfo uriInfo) {
        final Car car = carResourceAccess.requireViewableCar(carId, viewer);
        if (!carResourceAccess.isOwnerOrAdmin(car, viewer)) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
        final Long coverPictureId = coverPictureId(carId);
        return ConditionalJsonResponses.okOrNotModified(
                request,
                CarRepresentationVersions.etagValue(car, CarRepresentationVersions.PRIVATE, coverPictureId),
                VndMediaType.CAR_PRIVATE_V1_JSON,
                () -> CarPrivateDto.from(car, coverPictureId, uriInfo));
    }

    public Response getSummary(
            final long carId, final RydenUserDetails viewer, final Request request, final UriInfo uriInfo) {
        final Car car = carResourceAccess.requireViewableCar(carId, viewer);
        final CarCardWithMarket card = carService.getCarCard(carId);
        return ConditionalJsonResponses.okOrNotModified(
                request,
                CarRepresentationVersions.summaryEtagValue(car, card.card(), card.marketContext()),
                VndMediaType.CAR_SUMMARY_V1_JSON,
                () -> CarSummaryDto.from(card, uriInfo));
    }

    public Response deactivate(final long carId, final long ownerId) {
        carService.deactivateCar(ownerId, carId);
        return Response.noContent().build();
    }

    private Long coverPictureId(final long carId) {
        return carPictureService.findCoverPictureIdsByCarIds(List.of(carId)).get(carId);
    }
}
