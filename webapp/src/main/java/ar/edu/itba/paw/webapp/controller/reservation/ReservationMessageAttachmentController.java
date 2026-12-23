package ar.edu.itba.paw.webapp.controller.reservation;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.api.common.BinaryMediaTypes;
import ar.edu.itba.paw.webapp.support.ReservationMessageHttpSupport;

/**
 * Chat attachment bytes ({@code /reservations/{id}/messages/{messageId}/attachment}).
 * HTTP routing only.
 */
@Path("/reservations/{id}/messages/{messageId}/attachment")
@Component
public class ReservationMessageAttachmentController {

    private final ReservationMessageHttpSupport reservationMessageHttpSupport;

    @Autowired
    public ReservationMessageAttachmentController(
            final ReservationMessageHttpSupport reservationMessageHttpSupport) {
        this.reservationMessageHttpSupport = reservationMessageHttpSupport;
    }

    @GET
    @Produces({BinaryMediaTypes.IMAGE_ANY, BinaryMediaTypes.VIDEO_ANY, BinaryMediaTypes.APPLICATION_PDF,
            BinaryMediaTypes.MS_WORD, BinaryMediaTypes.MS_WORD_OPENXML, BinaryMediaTypes.MS_EXCEL,
            BinaryMediaTypes.MS_EXCEL_OPENXML, BinaryMediaTypes.MS_POWERPOINT, BinaryMediaTypes.MS_POWERPOINT_OPENXML,
            MediaType.TEXT_PLAIN, BinaryMediaTypes.APPLICATION_ZIP, BinaryMediaTypes.APPLICATION_X_ZIP,
            MediaType.APPLICATION_OCTET_STREAM})
    @PreAuthorize(
            "@reservationResourceAccess.canViewReservation(#id, @currentUserResolver.currentPrincipalOrNull())")
    public Response download(
            @P("id") @PathParam("id") final long reservationId,
            @PathParam("messageId") final long messageId,
            @Context final Request request) {
        return reservationMessageHttpSupport.downloadAttachment(reservationId, messageId, request);
    }
}
