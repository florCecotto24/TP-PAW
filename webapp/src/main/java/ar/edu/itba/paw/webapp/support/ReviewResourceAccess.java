package ar.edu.itba.paw.webapp.support;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.review.Review;
import ar.edu.itba.paw.services.review.ReviewService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Visibility rules for canonical review resources ({@code GET /reviews}, {@code GET /reviews/{id}}).
 *
 * Each predicate backs a {@code @PreAuthorize}: a caller who may not see the reviews gets {@code 401} without a
 * session and {@code 403} with one. The public branches of the collection query only rated reviews, so every
 * caller receives the same representation and total count.
 */
@Component
public final class ReviewResourceAccess {

    private final ReviewService reviewService;
    private final ReservationResourceAccess reservationResourceAccess;

    @Autowired
    public ReviewResourceAccess(
            final ReviewService reviewService, final ReservationResourceAccess reservationResourceAccess) {
        this.reviewService = reviewService;
        this.reservationResourceAccess = reservationResourceAccess;
    }

    /**
     * {@code GET /reviews} ({@code @PreAuthorize}): public unless filtered by {@code reservation},
     * which is restricted to the reservation's participants and admins.
     */
    public boolean canListReservationReviews(final String reservation, final RydenUserDetails viewer) {
        final Long reservationId = RestUriPaths.optionalId(reservation, "reservations");
        return reservationId == null || reservationResourceAccess.canViewReservation(reservationId, viewer);
    }

    /**
     * {@code POST /reviews} ({@code @PreAuthorize}): only the rider or the owner of the reservation. Without a
     * {@code reservationUri} it passes, and the form answers the {@code 400}.
     */
    public boolean canReview(final String reservationUri, final RydenUserDetails author) {
        final Long reservationId = RestUriPaths.optionalId(reservationUri, "reservations");
        return reservationId == null || reservationResourceAccess.takesPart(reservationId, author);
    }

    /**
     * Rated reviews are public (car page, user profile). Omitted reviews (no rating) are visible
     * only to reservation participants and admins. A review that does not exist passes, so the resource's own
     * lookup answers the {@code 404}.
     */
    public boolean canViewReview(final long reviewId, final RydenUserDetails viewer) {
        final Optional<Review> review = reviewService.getReviewById(reviewId);
        return review.isEmpty()
                || review.get().getRating().isPresent()
                || reservationResourceAccess.canViewReservation(review.get().getReservationId(), viewer);
    }
}
