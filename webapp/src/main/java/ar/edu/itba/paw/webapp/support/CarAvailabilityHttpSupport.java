package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.AvailabilityCreateInput;
import ar.edu.itba.paw.models.dto.car.AvailabilityPatchCommand;
import ar.edu.itba.paw.services.car.CarAvailabilityService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.dto.rest.AvailabilityDto;
import ar.edu.itba.paw.webapp.dto.rest.AvailabilityPrivateDto;
import ar.edu.itba.paw.webapp.form.car.AvailabilityCreateForm;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.util.RestUriUtils;
import ar.edu.itba.paw.webapp.validation.ValidationGroups;

/**
 * HTTP binding for car availability sub-resource (paged list, create/patch mapping).
 */
@Component
public final class CarAvailabilityHttpSupport {

    private final CarAvailabilityService carAvailabilityService;
    private final FormValidationSupport formValidationSupport;
    private final CarResourceAccess carResourceAccess;
    private final PaginationSupport paginationSupport;

    @Autowired
    public CarAvailabilityHttpSupport(
            final CarAvailabilityService carAvailabilityService,
            final FormValidationSupport formValidationSupport,
            final CarResourceAccess carResourceAccess,
            final PaginationSupport paginationSupport) {
        this.carAvailabilityService = carAvailabilityService;
        this.formValidationSupport = formValidationSupport;
        this.carResourceAccess = carResourceAccess;
        this.paginationSupport = paginationSupport;
    }

    public Response list(
            final long carId,
            final String from,
            final String until,
            final int page,
            final Integer pageSizeParam,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        carResourceAccess.requireViewableCar(carId, viewer);
        final PaginationParams paging = paginationSupport.forAvailabilities(page, pageSizeParam);
        final Page<CarAvailability> availabilityPage = carAvailabilityService.findCurrentByCar(
                carId, WallDateParams.parse(from), WallDateParams.parse(until),
                paging.getZeroBasedPage(), paging.getPageSize());
        return pagedAvailabilityDtos(
                availabilityPage.getContent().stream()
                        .map(row -> AvailabilityDto.fromPublic(row, uriInfo))
                        .collect(Collectors.toList()),
                paging,
                (int) availabilityPage.getTotalItems(),
                uriInfo);
    }

    public Response create(
            final long carId,
            final AvailabilityCreateForm form,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        if (form.withdraws()) {
            formValidationSupport.validate(form, ValidationGroups.OnWithdrawAvailability.class);
            return created(carAvailabilityService.applyOwnerWithdrawRangeByCar(
                    carId, form.getStartDate(), form.getEndDate()), uriInfo);
        }
        form.applyCreateDefaults();
        formValidationSupport.validate(form, ValidationGroups.OnCreateListing.class);
        final List<CarAvailability> created = carAvailabilityService.createListing(
                viewer.getUserId(), carId, toInput(form));
        return created(created.get(created.size() - 1), uriInfo);
    }

    private static Response created(final CarAvailability availability, final UriInfo uriInfo) {
        return Response.created(RestUriUtils.carAvailabilityUri(
                        uriInfo, availability.getCarId(), availability.getId()))
                .type(VndMediaType.AVAILABILITY_PRIVATE_V1_JSON)
                .entity(AvailabilityPrivateDto.from(availability, uriInfo))
                .build();
    }

    /** The owner and admins read the same rows with both types; whoever only sees the car, the current periods. */
    public Response get(
            final long carId,
            final long availabilityId,
            final RydenUserDetails viewer,
            final Request request,
            final UriInfo uriInfo) {
        final Car car = carResourceAccess.requireViewableCar(carId, viewer);
        final CarAvailability availability = carResourceAccess.canReadStoredAvailability(car, availabilityId, viewer)
                ? carAvailabilityService.getStoredForCar(carId, availabilityId)
                : carAvailabilityService.getCurrentForCar(carId, availabilityId);
        return ConditionalJsonResponses.okOrNotModified(
                request,
                etagValue(availability, "public"),
                VndMediaType.AVAILABILITY_V1_JSON,
                () -> AvailabilityDto.fromPublic(availability, uriInfo));
    }

    /** The period with its street number: whoever can see the car but not that number gets a 403. */
    public Response getPrivate(
            final long carId,
            final long availabilityId,
            final RydenUserDetails viewer,
            final Request request,
            final UriInfo uriInfo) {
        final Car car = carResourceAccess.requireViewableCar(carId, viewer);
        if (!carResourceAccess.canViewPrivateAvailability(car, availabilityId, viewer)) {
            throw new AccessDeniedException("You do not have permission to perform this action.");
        }
        final CarAvailability availability = carAvailabilityService.getStoredForCar(carId, availabilityId);
        return ConditionalJsonResponses.okOrNotModified(
                request,
                etagValue(availability, "private"),
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                () -> AvailabilityPrivateDto.from(availability, uriInfo));
    }

    /** A period only changes with {@link CarAvailability#change}, which moves its {@code updatedAt}. */
    private static String etagValue(final CarAvailability availability, final String representationKey) {
        return "availability-" + availability.getId() + "-" + representationKey
                + "-" + availability.getUpdatedAt().toInstant().toEpochMilli();
    }

    public Response patch(
            final long carId,
            final long availabilityId,
            final AvailabilityCreateForm form,
            final UriInfo uriInfo) {
        formValidationSupport.validate(form, ValidationGroups.OnPatchAvailability.class);
        final CarAvailability updated = carAvailabilityService.editAvailability(
                carId, availabilityId, toPatch(form));
        // A period a reservation uses is edited in new rows, one per run of days it still decides: the body is the
        // first one, which may have another URN, and the collection has them all.
        return Response.ok(AvailabilityPrivateDto.from(updated, uriInfo))
                .contentLocation(RestUriUtils.carAvailabilityUri(uriInfo, carId, updated.getId()))
                .link(RestUriUtils.carAvailabilitiesUri(uriInfo, carId), "collection")
                .type(VndMediaType.AVAILABILITY_PRIVATE_V1_JSON)
                .build();
    }

    public Response deleteOne(final long carId, final long availabilityId) {
        carAvailabilityService.applyOwnerWithdrawByCar(carId, availabilityId);
        return Response.noContent().build();
    }

    private static Response pagedAvailabilityDtos(
            final List<AvailabilityDto> dtos,
            final PaginationParams paging,
            final int totalItems,
            final UriInfo uriInfo) {
        return PaginationLinks.page(new GenericEntity<List<AvailabilityDto>>(dtos) {},
                uriInfo, paging.getPage(), paging.getPageSize(), totalItems);
    }

    private static AvailabilityPatchCommand toPatch(final AvailabilityCreateForm form) {
        return AvailabilityPatchCommand.builder()
                .startDate(form.getStartDate())
                .endDate(form.getEndDate())
                .dayPrice(form.getDayPrice())
                .startPointStreet(form.getStartPointStreet())
                .startPointNumber(form.getStartPointNumber())
                .neighborhoodId(RestUriPaths.optionalId(form.getNeighborhoodUri(), "neighborhoods"))
                .checkInTime(form.getCheckInTime())
                .checkOutTime(form.getCheckOutTime())
                .build();
    }

    private static AvailabilityCreateInput toInput(final AvailabilityCreateForm form) {
        return new AvailabilityCreateInput(
                form.getDayPrice(),
                form.getStartPointStreet(),
                form.getStartPointNumber(),
                RestUriPaths.optionalId(form.getNeighborhoodUri(), "neighborhoods"),
                form.getCheckInTime(),
                form.getCheckOutTime(),
                List.of(AvailabilityPeriod.of(form.getStartDate(), form.getEndDate())),
                List.of(form.getDayPrice()));
    }
}
