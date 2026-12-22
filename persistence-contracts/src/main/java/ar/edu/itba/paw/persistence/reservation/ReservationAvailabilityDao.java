package ar.edu.itba.paw.persistence.reservation;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.CarAvailability;

/**
 * N:N bridge rows between reservations and the {@code car_availability} rows that were considered
 * when pricing the reservation. The per-day winning availability is resolved at read time by date
 * range and {@code MAX(created_at)}; no per-row date segmentation is persisted.
 *
 * Access is restricted to
 * {@link ar.edu.itba.paw.services.reservation.ReservationAvailabilityServiceImpl}.
 */
public interface ReservationAvailabilityDao {

    /**
     * Persists the bridge rows linking {@code reservationId} to each given {@code availabilityIds}.
     * Call within the same transaction as
     * {@link ReservationDao#createReservationForCar}. Duplicate ids are de-duplicated.
     */
    void insertCoveringAvailabilities(long reservationId, Collection<Long> availabilityIds);

    /**
     * Removes every bridge row attached to {@code reservationId}. Used by the rider-side edit flow
     * before re-inserting the freshly-computed covering availabilities for the new period.
     */
    void deleteCoveringAvailabilities(long reservationId);

    /**
     * Whether some reservation priced its days with {@code availabilityId}. Such a row is the pickup snapshot
     * of that reservation, so it must not change in place.
     */
    boolean isReferencedByReservation(long availabilityId);

    /** Whether {@code riderId} has a reservation priced with {@code availabilityId}, in any status. */
    boolean isReservedByRider(long availabilityId, long riderId);

    /** Like {@link #isReservedByRider}, but only for a reservation whose payment receipt is in. */
    boolean isPaidByRider(long availabilityId, long riderId);

    /**
     * Returns the snapshot {@link CarAvailability} that drives pickup display (address, check-in /
     * check-out times) for the reservation: among the bridged candidates that {@code OFFERED}-cover
     * the reservation's first wall-calendar day, the one with the latest {@code created_at} wins
     * (ties broken by id). Anchors the rider-visible pickup info to the rows captured at pricing
     * time, so later owner edits that insert new availability rows on the same date range do not
     * mutate the address / times shown for already-bridged reservations.
     *
     * @return the winning {@code CarAvailability}; empty when the reservation has no bridge rows or
     *         when none of the bridged candidates is an OFFERED row covering the first day.
     */
    Optional<CarAvailability> findEffectivePickupAvailabilityForReservation(long reservationId);

    /**
     * Batch variant of {@link #findEffectivePickupAvailabilityForReservation} for scheduler jobs:
     * loads every bridge row for {@code reservationIds} in one query and resolves the winning
     * pickup snapshot per reservation in memory. Reservations without a winning snapshot are
     * absent from the returned map.
     */
    Map<Long, CarAvailability> findEffectivePickupAvailabilitiesForReservations(Collection<Long> reservationIds);
}
