package ar.edu.itba.paw.webapp.support;

import java.util.List;

import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;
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
    private final CarRepresentationSupport carRepresentationSupport;
    private final CarPictureService carPictureService;

    @Autowired
    public CarItemSupport(
            final CarService carService,
            final CarResourceAccess carResourceAccess,
            final CarRepresentationSupport carRepresentationSupport,
            final CarPictureService carPictureService) {
        this.carService = carService;
        this.carResourceAccess = carResourceAccess;
        this.carRepresentationSupport = carRepresentationSupport;
        this.carPictureService = carPictureService;
    }

    public Response get(
            final long carId,
            final RydenUserDetails viewer,
            final HttpHeaders httpHeaders,
            final Request request,
            final UriInfo uriInfo) {
        final Car car = carResourceAccess.requireViewableCar(carId, viewer);
        if (carRepresentationSupport.acceptsCarSummary(httpHeaders)) {
            return getSummary(car, request, uriInfo);
        }
        final Long coverPictureId = coverPictureId(carId);
        // Same pattern as user.private: explicit Accept opts into the plate-bearing MIME; non-owner/admin get 403.
        if (carRepresentationSupport.acceptsPrivateCar(httpHeaders)) {
            if (!carResourceAccess.isOwnerOrAdmin(car, viewer)) {
                throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
            }
            return ConditionalJsonResponses.okOrNotModified(
                    request,
                    CarRepresentationVersions.etagValue(car, CarRepresentationVersions.PRIVATE, coverPictureId),
                    VndMediaType.CAR_PRIVATE_V1_JSON,
                    () -> CarPrivateDto.from(car, coverPictureId, uriInfo));
        }
        return ConditionalJsonResponses.okOrNotModified(
                request,
                CarRepresentationVersions.etagValue(car, CarRepresentationVersions.DETAIL, coverPictureId),
                VndMediaType.CAR_V1_JSON,
                () -> CarDto.from(car, coverPictureId, uriInfo));
    }

    private Response getSummary(final Car car, final Request request, final UriInfo uriInfo) {
        final List<CarCard> cards = carService.findCarCards(List.of(car.getId()));
        if (cards.isEmpty()) {
            throw new CarNotFoundException(car.getId());
        }
        final CarCard card = cards.get(0);
        final ConsumerCarCardMarketContext marketContext =
                carService.resolveConsumerPriceMarketContexts(cards).get(car.getId());
        return ConditionalJsonResponses.okOrNotModified(
                request,
                CarRepresentationVersions.summaryEtagValue(car, card, marketContext),
                VndMediaType.CAR_SUMMARY_V1_JSON,
                () -> CarSummaryDto.fromCarCard(card, uriInfo, marketContext));
    }

    public Response deactivate(final long carId) {
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        if (!carService.deactivateCar(car.getOwnerId(), carId)) {
            throw new CarNotFoundException(carId);
        }
        return Response.noContent().build();
    }

    private Long coverPictureId(final long carId) {
        return carPictureService.findCoverPictureIdsByCarIds(List.of(carId)).get(carId);
    }
}
