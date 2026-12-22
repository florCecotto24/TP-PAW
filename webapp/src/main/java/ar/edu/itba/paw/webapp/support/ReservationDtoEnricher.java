package ar.edu.itba.paw.webapp.support;

import java.util.Optional;

import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.services.location.LocationService;
import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.webapp.dto.rest.ReservationDto;

@Component
public final class ReservationDtoEnricher {

    private final ReservationAvailabilityService reservationAvailabilityService;
    private final LocationService locationService;

    @Autowired
    public ReservationDtoEnricher(
            final ReservationAvailabilityService reservationAvailabilityService,
            final LocationService locationService) {
        this.reservationAvailabilityService = reservationAvailabilityService;
        this.locationService = locationService;
    }

    public ReservationDto toDto(final Reservation reservation, final long ownerId, final UriInfo uriInfo) {
        final boolean hasPaymentReceipt = reservation.getPaymentReceiptFileId().isPresent();
        final boolean hasRefundReceipt = reservation.getPaymentRefundReceiptFileId().isPresent();

        String pickupStreet = null;
        String pickupNumber = null;
        String checkInTime = null;
        String checkOutTime = null;

        final Optional<CarAvailability> pickupAvailability =
                reservationAvailabilityService.findEffectivePickupAvailabilityForReservation(reservation.getId());
        String pickupNeighborhood = null;
        if (pickupAvailability.isPresent()) {
            final CarAvailability av = pickupAvailability.get();
            pickupStreet = av.getStartPointStreet();
            // The door number is part of the reservation only once its payment receipt is in, as in the mails;
            // the owner reads it from the private availability.
            pickupNumber = hasPaymentReceipt ? av.getStartPointNumber().orElse(null) : null;
            checkInTime = av.getCheckInTime().toString();
            checkOutTime = av.getCheckOutTime().toString();
            pickupNeighborhood = av.getNeighborhoodId()
                    .flatMap(locationService::findNeighborhoodById)
                    .map(n -> n.getName())
                    .orElse(null);
        }

        return ReservationDto.builder(reservation, ownerId, uriInfo)
                .hasPaymentReceipt(hasPaymentReceipt)
                .hasRefundReceipt(hasRefundReceipt)
                .pickupStreet(pickupStreet)
                .pickupNumber(pickupNumber)
                .pickupNeighborhood(pickupNeighborhood)
                .checkInTime(checkInTime)
                .checkOutTime(checkOutTime)
                .build();
    }
}
