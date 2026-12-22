package ar.edu.itba.paw.webapp.controller.car;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.support.CarEarningsHttpSupport;

/**
 * Per-car earnings dashboard resource ({@code /cars/{id}/earnings}).
 * Accessible only to the car's owner and administrators.
 */
@Path("/cars/{id}/earnings")
@Component
public class CarEarningsController {

    private final CarEarningsHttpSupport carEarningsHttpSupport;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public CarEarningsController(final CarEarningsHttpSupport carEarningsHttpSupport) {
        this.carEarningsHttpSupport = carEarningsHttpSupport;
    }

    @GET
    @Produces(VndMediaType.CAR_EARNINGS_V1_JSON)
    @PreAuthorize("@carResourceAccess.canViewEarningsById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response getCarEarnings(@P("id") @PathParam("id") final long carId) {
        return carEarningsHttpSupport.getEarnings(carId, uriInfo);
    }
}
