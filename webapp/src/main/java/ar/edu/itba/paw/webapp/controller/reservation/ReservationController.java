package ar.edu.itba.paw.webapp.controller.reservation;

import java.math.BigDecimal;
import java.util.List;

import javax.validation.Valid;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.NotNull;
import javax.ws.rs.Consumes;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.PATCH;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.form.reservation.ReservationCreateForm;
import ar.edu.itba.paw.webapp.form.reservation.ReservationPatchForm;
import ar.edu.itba.paw.webapp.support.RestUriPaths;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.support.PaginationParams;
import ar.edu.itba.paw.webapp.support.PaginationSupport;
import ar.edu.itba.paw.webapp.support.ReservationItemSupport;
import ar.edu.itba.paw.webapp.support.ReservationListSupport;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarPowertrainList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTransmissionList;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarTypeList;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ValidReservationStatusList;

/**
 * Reservations resource ({@code /reservations}, {@code /reservations/{id}}).
 * HTTP routing only; list/item binding lives in {@code *Support} helpers.
 */
@Path("/reservations")
@Component
public class ReservationController {

    private final CurrentUserResolver currentUserResolver;
    private final PaginationSupport paginationSupport;
    private final ReservationListSupport reservationListSupport;
    private final ReservationItemSupport reservationItemSupport;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public ReservationController(
            final CurrentUserResolver currentUserResolver,
            final PaginationSupport paginationSupport,
            final ReservationListSupport reservationListSupport,
            final ReservationItemSupport reservationItemSupport) {
        this.currentUserResolver = currentUserResolver;
        this.paginationSupport = paginationSupport;
        this.reservationListSupport = reservationListSupport;
        this.reservationItemSupport = reservationItemSupport;
    }

    // A single collection whose visibility is a query-param filter, not a different
    // operation per role (see openapi.yaml): rider (self or admin) / owner (self or admin) / neither
    // (every reservation, admin only). @PreAuthorize checks it on the query params.
    @GET
    @Produces(VndMediaType.RESERVATION_SUMMARY_V1_JSON)
    @PreAuthorize("@reservationResourceAccess.canListReservations("
            + "#rider, #owner, @currentUserResolver.currentPrincipalOrNull())")
    public Response listReservations(
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSizeParam,
            @P("rider") @QueryParam("rider") final String rider,
            @P("owner") @QueryParam("owner") final String owner,
            @QueryParam("car") final String car,
            @QueryParam("status") @ValidReservationStatusList final List<String> status,
            @QueryParam("q") final String q,
            @QueryParam("category") @ValidCarTypeList final List<String> category,
            @QueryParam("transmission") @ValidCarTransmissionList final List<String> transmission,
            @QueryParam("powertrain") @ValidCarPowertrainList final List<String> powertrain,
            @DecimalMin(value = "0", message = "{validation.carSearch.price.negative}")
            @QueryParam("priceMin") final BigDecimal priceMin,
            @DecimalMin(value = "0", message = "{validation.carSearch.price.negative}")
            @QueryParam("priceMax") final BigDecimal priceMax,
            @QueryParam("rating") final List<String> rating,
            @QueryParam("sort") final String sort) {
        final PaginationParams paging = paginationSupport.forDefaultCollection(page, pageSizeParam);
        return reservationListSupport.listForViewer(
                paging,
                RestUriPaths.optionalId(rider, "users"),
                RestUriPaths.optionalId(owner, "users"),
                RestUriPaths.optionalId(car, "cars"),
                status,
                category,
                transmission,
                powertrain,
                priceMin,
                priceMax,
                rating,
                q,
                sort,
                uriInfo);
    }

    @GET
    @Path("/{id}")
    @Produces(VndMediaType.RESERVATION_V1_JSON)
    @PreAuthorize("@reservationResourceAccess.canViewReservation(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response getReservation(@P("id") @PathParam("id") final long id) {
        return reservationItemSupport.getItem(id, currentUserResolver.currentPrincipalOrNull(), uriInfo);
    }

    // The lower qs keeps a wildcard or missing Accept on getReservation: without it both methods tie.
    @GET
    @Path("/{id}")
    @Produces(VndMediaType.RESERVATION_SUMMARY_V1_JSON + ";qs=0.5")
    @PreAuthorize("@reservationResourceAccess.canViewReservation(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response getReservationSummary(@P("id") @PathParam("id") final long id) {
        return reservationItemSupport.getSummary(id, uriInfo);
    }

    @POST
    @Consumes(VndMediaType.RESERVATION_CREATE_V1_JSON)
    @Produces(VndMediaType.RESERVATION_V1_JSON)
    public Response createReservation(@NotNull @Valid final ReservationCreateForm form) {
        return reservationItemSupport.create(currentUserResolver.requireUserId(), form, uriInfo);
    }

    // The base "must be a participant or admin" gate is declarative below; the per-field escalation
    // to rider/owner (carReturned, startDate) depends on which fields the caller actually sent in
    // the PATCH body, so those narrower checks stay inside the reservation service.
    @PATCH
    @Path("/{id}")
    @Consumes(VndMediaType.RESERVATION_V1_JSON)
    @Produces(VndMediaType.RESERVATION_V1_JSON)
    @PreAuthorize("@reservationResourceAccess.canViewReservation(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response patchReservation(
            @P("id") @PathParam("id") final long id,
            @NotNull @Valid final ReservationPatchForm form) {
        return reservationItemSupport.patch(id, form, currentUserResolver.requirePrincipal(), uriInfo);
    }
}
