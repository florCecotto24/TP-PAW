package ar.edu.itba.paw.services.reservation;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.CarAvailability;

/**
 * N:N bridge between reservations and the {@code car_availability} rows considered when pricing
 * them. The per-day winning availability is resolved at read time by date range and
 * {@code MAX(created_at)}; no per-row date segmentation is persisted.
 */
public interface ReservationAvailabilityService {

    /**
     * Persists the bridge rows linking {@code reservationId} to each {@code availabilityIds}; joins
     * the caller's transaction when one is active. Duplicate ids are de-duplicated.
     */
    void insertCoveringAvailabilities(long reservationId, Collection<Long> availabilityIds);

    /**
     * Removes every bridge row attached to {@code reservationId}; joins the caller's transaction
     * when one is active. Used by the rider-side reservation edit flow to clear the old covering
     * availabilities before re-inserting the freshly computed ones.
     */
    void deleteCoveringAvailabilities(long reservationId);

    /**
     * Whether some reservation priced its days with {@code availabilityId}: that row is the reservation's
     * pickup snapshot and must not change in place.
     */
    boolean isReferencedByReservation(long availabilityId);

    /** Whether {@code riderId} has a reservation priced with {@code availabilityId}, in any status. */
    boolean isReservedByRider(long availabilityId, long riderId);

    /** Like {@link #isReservedByRider}, but only for a reservation whose payment receipt is in. */
    boolean isPaidByRider(long availabilityId, long riderId);

    /**
     * Returns the snapshot {@link CarAvailability} that drives pickup display (address,
     * check-in / check-out times) for the reservation. Among the bridged candidates that
     * {@code OFFERED}-cover the reservation's first wall-calendar day, the one with the latest
     * {@code createdAt} wins. Anchors the rider-visible pickup info to the rows captured at
     * pricing time, so later owner edits that insert new availability rows on the same date range
     * do not mutate the address / times shown for already-bridged reservations.
     */
    Optional<CarAvailability> findEffectivePickupAvailabilityForReservation(long reservationId);

    /**
     * Batch variant of {@link #findEffectivePickupAvailabilityForReservation} for scheduler jobs:
     * one query for every {@code reservationIds} bridge row, winner resolved per reservation in
     * memory. Reservations without a winning snapshot are absent from the returned map.
     */
    Map<Long, CarAvailability> findEffectivePickupAvailabilitiesForReservations(Collection<Long> reservationIds);
}
