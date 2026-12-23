package ar.edu.itba.paw.webapp.controller.reservation;

import java.io.IOException;
import java.io.InputStream;

import javax.ws.rs.Consumes;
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
import ar.edu.itba.paw.webapp.support.ReservationReceiptHttpSupport;

/** Rider payment proof ({@code /reservations/{id}/payment-receipt}). HTTP routing only. */
@Path("/reservations/{id}/payment-receipt")
@Component
public class ReservationPaymentReceiptController {

    private final ReservationReceiptHttpSupport reservationReceiptHttpSupport;

    @Context
    private HttpHeaders httpHeaders;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public ReservationPaymentReceiptController(
            final ReservationReceiptHttpSupport reservationReceiptHttpSupport) {
        this.reservationReceiptHttpSupport = reservationReceiptHttpSupport;
    }

    @GET
    @Produces({BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG, BinaryMediaTypes.IMAGE_GIF,
            BinaryMediaTypes.IMAGE_WEBP, BinaryMediaTypes.APPLICATION_PDF})
    @PreAuthorize(
            "@reservationResourceAccess.canViewReservation(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response download(@P("id") @PathParam("id") final long reservationId, @Context final Request request) {
        return reservationReceiptHttpSupport.downloadPayment(reservationId, request);
    }

    @PUT
    @Consumes({BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG, BinaryMediaTypes.IMAGE_GIF,
            BinaryMediaTypes.IMAGE_WEBP, BinaryMediaTypes.APPLICATION_PDF})
    @PreAuthorize("@reservationResourceAccess.isRider(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response upload(@P("id") @PathParam("id") final long reservationId, final InputStream body)
            throws IOException {
        return reservationReceiptHttpSupport.uploadPayment(reservationId, body, httpHeaders, uriInfo);
    }
}
