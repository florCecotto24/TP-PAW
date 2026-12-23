package ar.edu.itba.paw.webapp.controller.car;

import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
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
import ar.edu.itba.paw.webapp.support.BookableSegmentRepresentationSupport;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidIsoLocalDate;

/**
 * Bookable wall-day segments for the car-detail reservation picker
 * ({@code GET /cars/{id}/bookable-segments}); with {@code offered=true}, every offered day, for the owner's calendar.
 */
@Path("/cars/{id}/bookable-segments")
@Component
public class CarBookableSegmentController {

    private final BookableSegmentRepresentationSupport bookableSegmentRepresentationSupport;
    private final CurrentUserResolver currentUserResolver;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public CarBookableSegmentController(
            final BookableSegmentRepresentationSupport bookableSegmentRepresentationSupport,
            final CurrentUserResolver currentUserResolver) {
        this.bookableSegmentRepresentationSupport = bookableSegmentRepresentationSupport;
        this.currentUserResolver = currentUserResolver;
    }

    @GET
    @Produces(VndMediaType.BOOKABLE_SEGMENT_LIST_V1_JSON)
    @PreAuthorize("@carResourceAccess.canListBookableSegments("
            + "#id, #offered, @currentUserResolver.currentPrincipalOrNull())")
    public Response listBookableSegments(
            @P("id") @PathParam("id") final long carId,
            @QueryParam("from") @ValidIsoLocalDate(message = "{validation.isoDate.invalid}") final String from,
            @QueryParam("until") @ValidIsoLocalDate(message = "{validation.isoDate.invalid}") final String until,
            @P("offered") @QueryParam("offered") @DefaultValue("false") final boolean offered) {
        return bookableSegmentRepresentationSupport.listBookableSegments(
                carId, from, until, offered, currentUserResolver.currentPrincipalOrNull(), uriInfo);
    }
}
