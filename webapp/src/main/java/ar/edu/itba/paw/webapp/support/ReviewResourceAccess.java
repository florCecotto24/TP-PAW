package ar.edu.itba.paw.webapp.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.review.Review;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

import javax.ws.rs.ForbiddenException;

/**
 * Visibility rules for canonical review resources ({@code GET /reviews}, {@code GET /reviews/{id}}).
 *
 * Collection access for {@code ?reservation=} is enforced via {@code @PreAuthorize}
 * ({@link #canListReservationReviews}); public collection branches query only rated reviews so every
 * caller receives the same representation and total count. A single-resource GET that the caller
 * may not see yields {@code 403}.
 */
@Component
public final class ReviewResourceAccess {

    private final ReservationResourceAccess reservationResourceAccess;

    @Autowired
    public ReviewResourceAccess(final ReservationResourceAccess reservationResourceAccess) {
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
     * only to reservation participants and admins.
     */
    public boolean canViewReview(final Review review, final RydenUserDetails viewer) {
        if (review.getRating().isPresent()) {
            return true;
        }
        return reservationResourceAccess.canViewReservation(review.getReservationId(), viewer);
    }

    /** Single-resource gate: deny with {@code 403} when the caller cannot see the review. */
    public void requireCanViewReview(final Review review, final RydenUserDetails viewer) {
        if (!canViewReview(review, viewer)) {
            throw new ForbiddenException();
        }
    }
}
