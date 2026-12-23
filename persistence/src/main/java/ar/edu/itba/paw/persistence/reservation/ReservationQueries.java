package ar.edu.itba.paw.persistence.reservation;

import java.util.Arrays;
import java.util.List;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** JPQL fragments and status sets shared by the reservation DAOs of this package. */
final class ReservationQueries {

    /**
     * Preloads rider, car, owner and catalog labels for batch mail/scheduler jobs that call
     * {@code resolveOwnerFromReservation} / {@code resolveVehicleLabelFromReservation} / rider
     * display per row (avoids N {@code getUserById} / brand loads).
     */
    static final String FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL =
            "JOIN FETCH r.rider JOIN FETCH r.car c JOIN FETCH c.owner "
                    + "LEFT JOIN FETCH c.carModel cm LEFT JOIN FETCH cm.brand ";

    static final List<Reservation.Status> REFUND_ELIGIBLE_CANCELLED_STATUSES = Arrays.stream(Reservation.Status.values())
            .filter(Reservation.Status::mayOweRefund)
            .toList();

    static final List<Reservation.Status> RETURN_EMAIL_ACTIVE_STATUSES = Arrays.asList(
            Reservation.Status.ACCEPTED, Reservation.Status.STARTED);

    static final List<Reservation.Status> RIDER_REVIEW_INVITE_STATUSES = Arrays.asList(
            Reservation.Status.ACCEPTED, Reservation.Status.STARTED, Reservation.Status.FINISHED);

    static final List<Reservation.Status> REVIEW_AUTO_SKIP_STATUSES = Arrays.asList(
            Reservation.Status.ACCEPTED, Reservation.Status.STARTED, Reservation.Status.FINISHED);

    private ReservationQueries() {
    }
}
