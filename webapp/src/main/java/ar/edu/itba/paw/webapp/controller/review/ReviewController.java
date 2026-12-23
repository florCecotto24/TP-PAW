package ar.edu.itba.paw.webapp.controller.review;

import java.io.IOException;

import javax.ws.rs.Consumes;
import javax.ws.rs.DefaultValue;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.glassfish.jersey.media.multipart.FormDataParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.method.P;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;
import ar.edu.itba.paw.webapp.api.common.BinaryMediaTypes;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.support.RestUriPaths;
import ar.edu.itba.paw.webapp.support.CurrentUserResolver;
import ar.edu.itba.paw.webapp.support.MultipartUpload;
import ar.edu.itba.paw.webapp.support.ReviewRepresentationSupport;
import ar.edu.itba.paw.webapp.support.ReviewSubmitSupport;

/**
 * Canonical reviews resource ({@code /reviews}, {@code /reviews/{id}}). HTTP routing only.
 * Create and list share the same collection URI; creation receives {@code reservationUri} in multipart.
 */
@Path("/reviews")
@Component
public class ReviewController {

    private final CurrentUserResolver currentUserResolver;
    private final ReviewRepresentationSupport reviewRepresentationSupport;
    private final ReviewSubmitSupport reviewSubmitSupport;

    @Context
    private UriInfo uriInfo;

    @Autowired
    public ReviewController(
            final CurrentUserResolver currentUserResolver,
            final ReviewRepresentationSupport reviewRepresentationSupport,
            final ReviewSubmitSupport reviewSubmitSupport) {
        this.currentUserResolver = currentUserResolver;
        this.reviewRepresentationSupport = reviewRepresentationSupport;
        this.reviewSubmitSupport = reviewSubmitSupport;
    }

    @GET
    @Produces(VndMediaType.REVIEW_LIST_V1_JSON)
    @PreAuthorize("@reviewResourceAccess.canListReservationReviews("
            + "#reservation, @currentUserResolver.currentPrincipalOrNull())")
    public Response listReviews(
            @QueryParam("car") final String car,
            @QueryParam("recipient") final String recipient,
            @QueryParam("recipientRole") final ReservationParticipantRole recipientRole,
            @P("reservation") @QueryParam("reservation") final String reservation,
            @QueryParam("page") @DefaultValue("1") final int page,
            @QueryParam("pageSize") final Integer pageSizeParam) {
        return reviewRepresentationSupport.listReviews(
                RestUriPaths.optionalId(car, "cars"),
                RestUriPaths.optionalId(recipient, "users"),
                recipientRole,
                RestUriPaths.optionalId(reservation, "reservations"),
                page,
                pageSizeParam,
                uriInfo);
    }

    /**
     * Creates a review for a finished reservation. The reservation is identified by URN in the
     * multipart body ({@code reservationUri}), not by query string.
     */
    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @MultipartUpload(MultipartUpload.Kind.REVIEW)
    @Produces(VndMediaType.REVIEW_V1_JSON)
    @PreAuthorize("@reviewResourceAccess.canReview(#reservationUri, @currentUserResolver.currentPrincipalOrNull())")
    public Response submitReview(
            @P("reservationUri") @FormDataParam("reservationUri") final String reservationUri,
            @FormDataParam("rating") final Integer rating,
            @FormDataParam("comment") final String comment,
            @FormDataParam("image") final FormDataBodyPart imagePart) throws IOException {
        return reviewSubmitSupport.submit(
                currentUserResolver.requirePrincipal().getUserId(),
                reservationUri,
                rating,
                comment,
                imagePart,
                uriInfo);
    }

    @GET
    @Path("/{reviewId}")
    @Produces(VndMediaType.REVIEW_V1_JSON)
    @PreAuthorize("@reviewResourceAccess.canViewReview(#reviewId, @currentUserResolver.currentPrincipalOrNull())")
    public Response getReview(@P("reviewId") @PathParam("reviewId") final long reviewId) {
        return reviewRepresentationSupport.getReview(reviewId, uriInfo);
    }

    /**
     * The review's attached image (bytes). Its only URN; there is no generic {@code /image/{id}}.
     * {@code size} ({@code thumb} or {@code medium}) asks for a reduced copy; without it, the original.
     */
    @GET
    @Path("/{reviewId}/image")
    @Produces({BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG, BinaryMediaTypes.IMAGE_GIF,
            BinaryMediaTypes.IMAGE_WEBP})
    @PreAuthorize("@reviewResourceAccess.canViewReview(#reviewId, @currentUserResolver.currentPrincipalOrNull())")
    public Response getReviewImage(
            @P("reviewId") @PathParam("reviewId") final long reviewId,
            @QueryParam("size") final ImageSize size,
            @Context final Request request) {
        return reviewRepresentationSupport.getReviewImage(reviewId, size, request);
    }
}
