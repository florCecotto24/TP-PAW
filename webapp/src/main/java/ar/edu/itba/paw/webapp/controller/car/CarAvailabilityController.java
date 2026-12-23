package ar.edu.itba.paw.webapp.controller.car;

import javax.validation.Valid;
import javax.validation.constraints.NotNull;
import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.PATCH;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.form.car.AvailabilityCreateForm;
import ar.edu.itba.paw.webapp.support.CarAvailabilityHttpSupport;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidIsoLocalDate;

/** Car availability sub-resource ({@code /cars/{id}/availabilities}). HTTP routing only. */
@Path("/cars/{id}/availabilities")
@Component
public class CarAvailabilityController {

    private final CarAvailabilityHttpSupport carAvailabilityHttpSupport;
    private final CurrentUserResolver currentUserResolver;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public CarAvailabilityController(
            final CarAvailabilityHttpSupport carAvailabilityHttpSupport,
            final CurrentUserResolver currentUserResolver) {
        this.carAvailabilityHttpSupport = carAvailabilityHttpSupport;
        this.currentUserResolver = currentUserResolver;
    }

    @GET
    @Produces(VndMediaType.AVAILABILITY_LIST_V1_JSON)
    public Response listAvailabilities(
            @PathParam("id") final long carId,
            @QueryParam("from") @ValidIsoLocalDate(message = "{validation.isoDate.invalid}") final String from,
            @QueryParam("until") @ValidIsoLocalDate(message = "{validation.isoDate.invalid}") final String until,
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSizeParam) {
        return carAvailabilityHttpSupport.list(
                carId,
                from,
                until,
                page,
                pageSizeParam,
                currentUserResolver.currentPrincipalOrNull(),
                uriInfo);
    }

    @POST
    @Consumes(VndMediaType.AVAILABILITY_V1_JSON)
    @Produces(VndMediaType.AVAILABILITY_PRIVATE_V1_JSON)
    @PreAuthorize("@carResourceAccess.isOwnerById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response createAvailability(
            @P("id") @PathParam("id") final long carId,
            @NotNull @Valid final AvailabilityCreateForm form) {
        return carAvailabilityHttpSupport.create(
                carId, form, currentUserResolver.currentPrincipalOrNull(), uriInfo);
    }

    @GET
    @Path("/{availabilityId}")
    @Produces(VndMediaType.AVAILABILITY_V1_JSON)
    public Response getAvailability(
            @PathParam("id") final long carId,
            @PathParam("availabilityId") final long availabilityId,
            @Context final Request request) {
        return carAvailabilityHttpSupport.get(
                carId, availabilityId, currentUserResolver.currentPrincipalOrNull(), request, uriInfo);
    }

    // The lower qs keeps a wildcard or missing Accept on getAvailability.
    @GET
    @Path("/{availabilityId}")
    @Produces(VndMediaType.AVAILABILITY_PRIVATE_V1_JSON + ";qs=0.5")
    public Response getPrivateAvailability(
            @PathParam("id") final long carId,
            @PathParam("availabilityId") final long availabilityId,
            @Context final Request request) {
        return carAvailabilityHttpSupport.getPrivate(
                carId, availabilityId, currentUserResolver.currentPrincipalOrNull(), request, uriInfo);
    }

    @PATCH
    @Path("/{availabilityId}")
    @Consumes(VndMediaType.AVAILABILITY_V1_JSON)
    @Produces(VndMediaType.AVAILABILITY_PRIVATE_V1_JSON)
    @PreAuthorize("@carResourceAccess.isOwnerById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response patchAvailability(
            @P("id") @PathParam("id") final long carId,
            @PathParam("availabilityId") final long availabilityId,
            @NotNull @Valid final AvailabilityCreateForm form) {
        return carAvailabilityHttpSupport.patch(carId, availabilityId, form, uriInfo);
    }

    @DELETE
    @Path("/{availabilityId}")
    @PreAuthorize("@carResourceAccess.isOwnerById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response deleteAvailability(
            @P("id") @PathParam("id") final long carId,
            @PathParam("availabilityId") final long availabilityId) {
        return carAvailabilityHttpSupport.deleteOne(carId, availabilityId);
    }
}
