package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/** Hypermedia links for reservation resources. */
public final class ReservationLinks {

    private ReservationLinks() {
    }

    public static ReservationBuilder reservation(
            final Reservation reservation,
            final long ownerId,
            final UriInfo uriInfo) {
        return new ReservationBuilder(reservation, ownerId, uriInfo);
    }

    public static final class ReservationBuilder {

        private final Reservation reservation;
        private final long ownerId;
        private final UriInfo uriInfo;

        private ReservationBuilder(
                final Reservation reservation,
                final long ownerId,
                final UriInfo uriInfo) {
            this.reservation = reservation;
            this.ownerId = ownerId;
            this.uriInfo = uriInfo;
        }

        public ReservationLinksDto build() {
            final long reservationId = reservation.getId();
            ReservationLinksDto links = ReservationLinksDto.ofSelf(RestUriUtils.reservationUri(uriInfo, reservationId).toString())
                    .withCar(RestUriUtils.carUri(uriInfo, reservation.getCarId()).toString())
                    .withRider(RestUriUtils.userUri(uriInfo, reservation.getRiderId()).toString())
                    .withOwner(RestUriUtils.userUri(uriInfo, ownerId).toString())
                    .withMessages(RestUriUtils.reservationMessagesUri(uriInfo, reservationId).toString())
                    .withReviews(RestUriUtils.reservationReviewsUri(uriInfo, reservationId).toString());
            links = links.withPaymentReceipt(RestUriUtils.reservationPaymentReceiptUri(uriInfo, reservationId).toString());
            links = links.withRefundReceipt(RestUriUtils.reservationRefundReceiptUri(uriInfo, reservationId).toString());
            return links;
        }
    }

    public static ReservationLinksDto forCard(final ReservationCard card, final UriInfo uriInfo) {
        final long reservationId = card.getReservationId();
        ReservationLinksDto links = ReservationLinksDto.ofSelf(RestUriUtils.reservationUri(uriInfo, reservationId).toString())
                .withCar(RestUriUtils.carUri(uriInfo, card.getCarId()).toString())
                .withRider(RestUriUtils.userUri(uriInfo, card.getRiderId()).toString())
                .withOwner(RestUriUtils.userUri(uriInfo, card.getOwnerId()).toString())
                .withMessages(RestUriUtils.reservationMessagesUri(uriInfo, reservationId).toString())
                .withReviews(RestUriUtils.reservationReviewsUri(uriInfo, reservationId).toString());
        // Same canonical cover URI as CarLinks: the cover picture's own URN.
        if (card.getCoverPictureId() > 0) {
            links = links.withCover(RestUriUtils.carPictureUri(uriInfo, card.getCarId(), card.getCoverPictureId()).toString());
        }
        return links;
    }
}
