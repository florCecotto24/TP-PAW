package ar.edu.itba.paw.webapp.controller.car;

import java.io.IOException;
import java.io.InputStream;

import javax.ws.rs.Consumes;
import javax.ws.rs.DELETE;
import javax.ws.rs.GET;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.BinaryMediaTypes;
import ar.edu.itba.paw.webapp.support.CarInsuranceHttpSupport;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;

/**
 * Car insurance document ({@code /cars/{id}/insurance}). HTTP routing only.
 * Owner/admin gates are declarative ({@code @PreAuthorize} on {@code carResourceAccess}).
 */
@Path("/cars/{id}/insurance")
@Component
public class CarInsuranceController {

    private final CarInsuranceHttpSupport carInsuranceHttpSupport;
    private final CurrentUserResolver currentUserResolver;

    @Context
    private HttpHeaders httpHeaders;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public CarInsuranceController(
            final CarInsuranceHttpSupport carInsuranceHttpSupport,
            final CurrentUserResolver currentUserResolver) {
        this.carInsuranceHttpSupport = carInsuranceHttpSupport;
        this.currentUserResolver = currentUserResolver;
    }

    @GET
    @Produces({BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG, BinaryMediaTypes.IMAGE_GIF,
            BinaryMediaTypes.IMAGE_WEBP, BinaryMediaTypes.APPLICATION_PDF})
    @PreAuthorize("@carResourceAccess.isOwnerOrAdminById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response downloadInsurance(@P("id") @PathParam("id") final long carId, @Context final Request request) {
        return carInsuranceHttpSupport.download(carId, request);
    }

    @PUT
    @Consumes({BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG, BinaryMediaTypes.IMAGE_GIF,
            BinaryMediaTypes.IMAGE_WEBP, BinaryMediaTypes.APPLICATION_PDF})
    @PreAuthorize("@carResourceAccess.isOwnerById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response uploadInsurance(@P("id") @PathParam("id") final long carId, final InputStream body)
            throws IOException {
        return carInsuranceHttpSupport.upload(
                carId, body, currentUserResolver.currentPrincipalOrNull(), httpHeaders, uriInfo);
    }

    @DELETE
    @PreAuthorize("@carResourceAccess.isOwnerById(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response deleteInsurance(@P("id") @PathParam("id") final long carId) {
        return carInsuranceHttpSupport.delete(carId, currentUserResolver.currentPrincipalOrNull());
    }
}
