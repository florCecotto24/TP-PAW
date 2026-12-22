package ar.edu.itba.paw.webapp.support;

import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.webapp.dto.rest.ReservationDto;

@Component
public final class ReservationDtoEnricher {

    private final ReservationAvailabilityService reservationAvailabilityService;

    @Autowired
    public ReservationDtoEnricher(
            final ReservationAvailabilityService reservationAvailabilityService) {
        this.reservationAvailabilityService = reservationAvailabilityService;
    }

    public ReservationDto toDto(final Reservation reservation, final long ownerId, final UriInfo uriInfo) {
        return ReservationDto.builder(reservation, ownerId, uriInfo)
                .hasPaymentReceipt(reservation.getPaymentReceiptFileId().isPresent())
                .hasRefundReceipt(reservation.getPaymentRefundReceiptFileId().isPresent())
                .pickupAvailabilityId(reservationAvailabilityService
                        .findEffectivePickupAvailabilityForReservation(reservation.getId())
                        .map(CarAvailability::getId)
                        .orElse(null))
                .build();
    }
}
