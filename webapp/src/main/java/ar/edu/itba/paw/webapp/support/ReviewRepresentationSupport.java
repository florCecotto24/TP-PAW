package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.domain.review.Review;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.review.ReviewService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.ReviewDto;
import ar.edu.itba.paw.webapp.form.review.ReviewListQueryForm;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/** REST representations for canonical review collections and items. */
@Component
public final class ReviewRepresentationSupport {

    private final ReviewService reviewService;
    private final ReviewResourceAccess reviewResourceAccess;
    private final PaginationSupport paginationSupport;
    private final FormValidationSupport formValidationSupport;
    private final ImageService imageService;

    @Autowired
    public ReviewRepresentationSupport(
            final ReviewService reviewService,
            final ReviewResourceAccess reviewResourceAccess,
            final PaginationSupport paginationSupport,
            final FormValidationSupport formValidationSupport,
            final ImageService imageService) {
        this.reviewService = reviewService;
        this.reviewResourceAccess = reviewResourceAccess;
        this.paginationSupport = paginationSupport;
        this.formValidationSupport = formValidationSupport;
        this.imageService = imageService;
    }

    public Response listReviews(
            final Long carId,
            final Long recipientUserId,
            final Long reservationId,
            final int page,
            final Integer pageSizeParam,
            final UriInfo uriInfo) {
        final ReviewListQueryForm query = ReviewListQueryForm.of(carId, recipientUserId, reservationId);
        formValidationSupport.validate(query);
        return switch (query.filter()) {
            case RESERVATION -> listReservationReviews(
                    query.requireReservationId(), page, pageSizeParam, uriInfo);
            case CAR -> listCarReviews(query.requireCarId(), page, pageSizeParam, uriInfo);
            case RECIPIENT_USER -> listRecipientUserReviews(
                    query.requireRecipientUserId(), page, pageSizeParam, uriInfo);
            case NONE -> listPublicReviews(page, pageSizeParam, uriInfo);
        };
    }

    public Response getReview(final long reviewId, final RydenUserDetails viewer, final UriInfo uriInfo) {
        final Review review = reviewService.getReviewById(reviewId)
                .orElseThrow(NotFoundException::new);
        reviewResourceAccess.requireCanViewReview(review, viewer);
        return Response.ok(ReviewDto.from(review, uriInfo)).build();
    }

    /**
     * {@code GET /reviews/{id}/image}: the review's image bytes, with the review's visibility rules.
     * {@code size} picks a reduced copy ({@code null}: the original).
     */
    public Response getReviewImage(
            final long reviewId, final ImageSize size, final RydenUserDetails viewer, final Request request) {
        final Review review = reviewService.getReviewById(reviewId)
                .orElseThrow(NotFoundException::new);
        reviewResourceAccess.requireCanViewReview(review, viewer);
        final long imageId = review.getImage().orElseThrow(NotFoundException::new).getId();
        return imageService.getImageContent(imageId, size)
                .map(content -> CacheableBinaryResponses.of(request, content))
                .orElseThrow(NotFoundException::new);
    }

    private Response listReservationReviews(
            final long reservationId,
            final int page,
            final Integer pageSizeParam,
            final UriInfo uriInfo) {
        final PaginationParams paging = paginationSupport.forCarReviews(page, pageSizeParam);
        final Page<Review> reviews = reviewService.getReservationReviewEntities(
                reservationId, paging.getZeroBasedPage(), paging.getPageSize());
        return pagedReviews(reviews, paging, uriInfo);
    }

    private Response listPublicReviews(
            final int page,
            final Integer pageSizeParam,
            final UriInfo uriInfo) {
        final PaginationParams paging = paginationSupport.forCarReviews(page, pageSizeParam);
        final Page<Review> reviews =
                reviewService.getPublicReviewEntities(paging.getZeroBasedPage(), paging.getPageSize());
        return pagedReviews(reviews, paging, uriInfo);
    }

    private Response listCarReviews(
            final long carId,
            final int page,
            final Integer pageSizeParam,
            final UriInfo uriInfo) {
        final PaginationParams paging = paginationSupport.forCarReviews(page, pageSizeParam);
        final Page<Review> reviews = reviewService.getCarPublicReviewEntities(
                carId, paging.getZeroBasedPage(), paging.getPageSize());
        return pagedReviews(reviews, paging, uriInfo);
    }

    private Response listRecipientUserReviews(
            final long recipientUserId,
            final int page,
            final Integer pageSizeParam,
            final UriInfo uriInfo) {
        final PaginationParams paging = paginationSupport.forCarReviews(page, pageSizeParam);
        final Page<Review> reviews = reviewService.getReviewsReceivedByUserEntities(
                recipientUserId, paging.getZeroBasedPage(), paging.getPageSize());
        return pagedReviews(reviews, paging, uriInfo);
    }

    private Response pagedReviews(
            final Page<Review> reviews,
            final PaginationParams paging,
            final UriInfo uriInfo) {
        final List<ReviewDto> dtos = reviews.getContent().stream()
                .map(review -> ReviewDto.from(review, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return PaginationLinks.emptyPage(uriInfo, paging.getPage(), paging.getPageSize(), reviews.getTotalItems());
        }
        final Response.ResponseBuilder builder =
                Response.ok(new GenericEntity<List<ReviewDto>>(dtos) {})
                        .type(VndMediaType.REVIEW_LIST_V1_JSON)
                        .header(PaginationLinks.TOTAL_COUNT_HEADER, reviews.getTotalItems());
        PaginationLinks.add(
                builder, uriInfo, paging.getPage(), paging.getPageSize(), (int) reviews.getTotalItems());
        return builder.build();
    }
}
