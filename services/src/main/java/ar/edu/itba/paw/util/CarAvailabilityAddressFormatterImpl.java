package ar.edu.itba.paw.util;

import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.services.location.LocationService;

/**
 * {@link CarAvailabilityAddressFormatter} implementation backed by {@link LocationService} for neighborhood lookups.
 * Transaction boundaries are provided by callers; this type stays {@code final} and is not proxied for AOP.
 *
 * Resolves neighborhood names via {@link CarAvailability#getNeighborhoodId()} + {@link LocationService}
 * only — never navigates the LAZY {@code neighborhood} association (avoids N+1 / LIE in mail jobs).
 */
@Component
public final class CarAvailabilityAddressFormatterImpl implements CarAvailabilityAddressFormatter {

    private final LocationService locationService;

    @Autowired
    public CarAvailabilityAddressFormatterImpl(final LocationService locationService) {
        this.locationService = locationService;
    }

    @Override
    public String formatPublicPickupLocation(final CarAvailability availability) {
        return withNeighborhood(trimmedStreet(availability), availability);
    }

    @Override
    public String formatRiderReservationHandoverSummary(
            final CarAvailability availability, final Reservation reservation) {
        // The rider may see the door number once the payment receipt is uploaded.
        return reservation.getPaymentReceiptFileId().isPresent()
                ? formatOwnerReservationHandoverSummary(availability)
                : formatPublicPickupLocation(availability);
    }

    @Override
    public String formatOwnerReservationHandoverSummary(final CarAvailability availability) {
        final String street = trimmedStreet(availability);
        final Optional<String> number = availability.getStartPointNumber().map(String::trim);
        final String streetWithNumber = number.isEmpty()
                ? street
                : (street.isBlank() ? number.get() : street + " " + number.get());
        return withNeighborhood(streetWithNumber, availability);
    }

    private static String trimmedStreet(final CarAvailability availability) {
        return availability.getStartPointStreet() == null ? "" : availability.getStartPointStreet().trim();
    }

    private String withNeighborhood(final String street, final CarAvailability availability) {
        final String neighborhoodName = availability.getNeighborhoodId()
                .flatMap(id -> locationService.findNeighborhoodById(id))
                .map(Neighborhood::getName)
                .orElse("")
                .trim();
        if (neighborhoodName.isEmpty()) {
            return street;
        }
        return street.isBlank() ? neighborhoodName : street + ", " + neighborhoodName;
    }
}
