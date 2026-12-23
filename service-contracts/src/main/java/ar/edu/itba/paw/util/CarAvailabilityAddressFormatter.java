package ar.edu.itba.paw.util;

import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.reservation.Reservation;

/**
 * Builds human-readable handover address lines from a {@link CarAvailability} row.
 * Combines street, optional door number, and neighborhood label resolved from the location service.
 * Intended for reservation detail views and email payloads; does not read or write persistence.
 */
public interface CarAvailabilityAddressFormatter {

    /** Public pickup line (street + neighborhood, no door number) read from a {@link CarAvailability}. */
    String formatPublicPickupLocation(CarAvailability availability);

    /** Handover address for rider-facing emails: the door number shows only once the payment receipt is in. */
    String formatRiderReservationHandoverSummary(CarAvailability availability, Reservation reservation);

    /** Handover address for owner-facing emails: always with the door number. */
    String formatOwnerReservationHandoverSummary(CarAvailability availability);
}
