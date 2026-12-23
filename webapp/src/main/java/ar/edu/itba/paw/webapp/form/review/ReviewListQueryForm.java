package ar.edu.itba.paw.webapp.form.review;

import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;
import ar.edu.itba.paw.webapp.validation.constraint.review.ValidReviewListQuery;

/**
 * Query params for {@code GET /reviews}: at most one of {@code carId}, {@code recipientUserId} or
 * {@code reservationId}; {@code recipientRole} narrows {@code recipientUserId}. Without filters the collection
 * lists every public (rated) review.
 */
@ValidReviewListQuery
public final class ReviewListQueryForm {

    public enum Filter {
        CAR,
        RECIPIENT_USER,
        RESERVATION,
        NONE
    }

    private Long carId;
    private Long recipientUserId;
    private ReservationParticipantRole recipientRole;
    private Long reservationId;

    public static ReviewListQueryForm of(
            final Long carId,
            final Long recipientUserId,
            final ReservationParticipantRole recipientRole,
            final Long reservationId) {
        final ReviewListQueryForm form = new ReviewListQueryForm();
        form.carId = carId;
        form.recipientUserId = recipientUserId;
        form.recipientRole = recipientRole;
        form.reservationId = reservationId;
        return form;
    }

    public Long getCarId() {
        return carId;
    }

    public Long getRecipientUserId() {
        return recipientUserId;
    }

    public ReservationParticipantRole getRecipientRole() {
        return recipientRole;
    }

    public Long getReservationId() {
        return reservationId;
    }

    public Filter filter() {
        if (carId != null) {
            return Filter.CAR;
        }
        if (recipientUserId != null) {
            return Filter.RECIPIENT_USER;
        }
        if (reservationId != null) {
            return Filter.RESERVATION;
        }
        return Filter.NONE;
    }

    public long requireCarId() {
        return carId;
    }

    public long requireRecipientUserId() {
        return recipientUserId;
    }

    public long requireReservationId() {
        return reservationId;
    }
}
