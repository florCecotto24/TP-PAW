package ar.edu.itba.paw.services.car;


import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.dto.car.AvailabilityCreateInput;
import ar.edu.itba.paw.models.dto.car.AvailabilityPatchCommand;
import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;

/**
 * Wall-calendar availability segments attached to a car ({@code car_availability} style persistence).
 * Dates are interpreted in the car wall zone when combined with reservation rules elsewhere; this contract only
 * moves rows in and out of storage. Callers own validation and transaction boundaries.
 * Implementations use {@code CarAvailabilityDao} only.
 */
public interface CarAvailabilityService {

    /** Availability row by id, when present. */
    Optional<CarAvailability> findById(long availabilityId);

    /**
     * A current period of the car: an offered row that still decides at least one day, as
     * {@link #findCurrentByCar} lists them.
     *
     * @throws ar.edu.itba.paw.exception.car.CarAvailabilityNotFoundException when the row does not exist, is of
     *         another car, or was withdrawn or covered by newer ones
     */
    CarAvailability getCurrentForCar(long carId, long availabilityId);

    /**
     * A row of the car its owner can still read: a current period, a withdrawal, or the period a reservation was
     * priced with, whatever happened to it later.
     *
     * @throws ar.edu.itba.paw.exception.car.CarAvailabilityNotFoundException when it is none of those
     */
    CarAvailability getStoredForCar(long carId, long availabilityId);

    /**
     * The single availability row that is effective for {@code day} on a given car: the most recent row whose window
     * contains it. When the effective row is {@link CarAvailability.Kind#WITHDRAWN}, the day is not
     * bookable; otherwise its {@code dayPrice} is the effective price.
     */
    Optional<CarAvailability> findEffectiveForDayByCar(long carId, LocalDate day);

    /**
     * All availability rows for {@code carId} whose window overlaps {@code [from, to]}, ordered by {@code createdAt}
     * descending, with the values the database has now even when the request had already loaded them.
     */
    List<CarAvailability> findOverlappingRangeByCar(long carId, LocalDate from, LocalDate to);

    /** All availability segments for the car. */
    List<CarAvailability> findByCarId(long carId);

    /**
     * The current periods of the car: its offered rows that still decide at least one day, ordered by start date.
     * {@code from} and {@code until} may be null; with them, only the periods that share a day with that range.
     *
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when {@code until} is before {@code from}
     */
    Page<CarAvailability> findCurrentByCar(long carId, LocalDate from, LocalDate until, int page, int pageSize);

    /** Batch load: rows for the given car ids whose {@code end_inclusive} is on or after {@code minEndDate}. */
    /**
     * Availability rows for the given car ids whose window reaches {@code minEndDate} or later.
     * When {@code minEndDate} is {@code null}, every row for those cars is returned.
     */
    List<CarAvailability> findByCarIdsEndingOnOrAfter(Collection<Long> carIds, LocalDate minEndDate);

    /**
     * Checks a new minimum of rental days against the periods of the car that still decide some day from today on: a
     * rider could not book one shorter than it. Periods that ended do not count.
     *
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when one of them is shorter
     *         ({@link ar.edu.itba.paw.exception.MessageKeys#CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD})
     */
    void requireMinimumFitsPeriods(long carId, int minimumRentalDays);

    /**
     * Withdraws a current period: its row stops being one, and the days it decided are no longer offered. Days a
     * newer period decides keep that period. The row is deleted, unless a reservation was priced with it (its
     * pickup snapshot): then it stays, covered. Where an offered row would decide one of those days again, a
     * {@link CarAvailability.Kind#WITHDRAWN} row covers it.
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when the car does not exist
     * @throws ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException when the car is deactivated
     * @throws ar.edu.itba.paw.exception.car.CarAvailabilityNotFoundException when it is not a current period of
     *         {@code carId}
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when an active reservation
     *         overlaps the days it decides
     */
    void applyOwnerWithdrawByCar(long carId, long availabilityId);

    /**
     * Withdraws a contiguous wall-day range, whatever periods its days come from, by creating a
     * {@link CarAvailability.Kind#WITHDRAWN} row for {@code [startInclusive, endInclusive]}, which may start in the
     * past.
     *
     * @return the created row
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when the car does not exist
     * @throws ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException when the car is deactivated
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when the dates are out of order
     *         or the range ends before today or after the last day an owner may publish
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when an active reservation
     *         overlaps the range
     * @throws ar.edu.itba.paw.exception.car.CarAvailabilityNothingToWithdrawException when the car offers none
     *         of those days
     */
    CarAvailability applyOwnerWithdrawRangeByCar(long carId, LocalDate startInclusive, LocalDate endInclusive);

    /**
     * Whether each car has a day a rider could book, whatever the status of the car: {@code true} when
     * {@link #getBookableSegmentsForRiderDatePickerByCar} would return a non-empty list if it were active.
     */
    Map<Long, Boolean> hasRiderBookableSegmentsByCarIds(Collection<Long> carIds, Instant now);

    /**
     * The wall-day segments of the car a rider can book, none unless it is
     * {@link ar.edu.itba.paw.models.domain.car.Car.Status#ACTIVE} (a booking asks for the same) or while its model
     * waits for approval, each carrying the effective per-day
     * attributes: {@code dayPrice}, {@code checkInTime}, {@code checkOutTime}, and a pre-formatted public
     * pickup location string. Each day's effective values come from the most recently created OFFERED
     * availability that covers that day. Contiguous days are merged into the same segment iff their full
     * projection is identical. The first day of each segment is clipped using its own {@code checkInTime}
     * and the rider pickup-lead policy relative to the current time. With {@code from} or {@code until} (both may be
     * null), only the segments that share a day with that range, each one whole.
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when the car does not exist
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when {@code until} is before {@code from}
     */
    List<BookableSegmentProjection> getBookableSegmentsForRiderDatePickerByCar(
            long carId, LocalDate from, LocalDate until);

    /**
     * Every offered wall-day segment for the car, for the owner's calendar: reserved days and days inside the
     * pickup lead included, whatever the status of the car. Same merging and range rules as
     * {@link #getBookableSegmentsForRiderDatePickerByCar}.
     *
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when {@code until} is before {@code from}
     */
    List<BookableSegmentProjection> getOfferedSegmentsByCar(long carId, LocalDate from, LocalDate until);

    /**
     * Atomic owner-side "publish availability" flow ({@code POST /cars/{id}/availabilities}).
     * Performs every server-side gate in a single transaction (fail-fast):
     * <ol>
     *   <li>Reject when the owner of the car is currently blocked
     *       ({@link ar.edu.itba.paw.exception.MessageKeys#CAR_MUTATION_OWNER_BLOCKED}).</li>
     *   <li>Reject when the owner has no valid CBU yet
     *       ({@link ar.edu.itba.paw.exception.MessageKeys#CAR_PUBLISH_CBU_REQUIRED}).</li>
     *   <li>Re-validate the rider pickup lead time on every period start and the
     *       publish horizon against the wall calendar.</li>
     *   <li>Once the car is locked, reject when it has no model
     *       ({@link ar.edu.itba.paw.exception.MessageKeys#CAR_ACTIVATE_MODEL_REQUIRED}), or one still pending
     *       validation ({@link ar.edu.itba.paw.exception.MessageKeys#CAR_CREATE_MODEL_PENDING}).</li>
     *   <li>Reject a period shorter than the car's {@code minimumRentalDays}
     *       ({@link ar.edu.itba.paw.exception.MessageKeys#CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD}), which this flow
     *       never changes.</li>
     *   <li>Persist the availability rows.</li>
     * </ol>
     *
     * @param ownerUserId id of the signed-in user attempting the publication
     * @param carId       car primary key
     * @param input       form-derived availability payload
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when {@code ownerUserId} has no such car
     * @throws ar.edu.itba.paw.exception.car.CarValidationException                   on any of the
     *         publish-gate failures listed above
     * @throws ar.edu.itba.paw.exception.car.AvailabilityRiderLeadViolationException  when a
     *         period start violates the rider pickup lead time
     */
    List<CarAvailability> createListing(long ownerUserId, long carId, AvailabilityCreateInput input);

    /**
     * Atomic owner-side edit of one current period ({@code PATCH} on it). What {@code patch} leaves out keeps the
     * value the period has once the car is locked, so two edits of different fields at the same time both stay.
     * The resulting terms are validated: order of the dates, check-in and check-out times, a neighborhood, the
     * rider pickup lead (skipped when the start is unchanged) and the publish horizon. Days a newer row decides
     * keep it.
     *
     * <p>The row changes in place, so it keeps its URN and its precedence, unless a reservation was priced with
     * it (its pickup snapshot): then OFFERED rows with the new terms go on top of it, and the first of them is
     * returned. In both cases, the days the period drops are no longer offered: a WITHDRAWN row covers those an
     * offered row would decide again.</p>
     *
     * @throws ar.edu.itba.paw.exception.car.CarNotFoundException when the car does not exist
     * @throws ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException when the car is deactivated
     * @throws ar.edu.itba.paw.exception.car.CarAvailabilityNotFoundException         when it is not a
     *         current period of {@code carId}
     * @throws ar.edu.itba.paw.exception.car.CarValidationException                   when any other gate fails
     * @throws ar.edu.itba.paw.exception.car.AvailabilityRiderLeadViolationException  when the
     *         new start violates the rider pickup lead (and changed vs. the original start)
     */
    CarAvailability editAvailability(long ownerUserId, long carId, long availabilityId, AvailabilityPatchCommand patch);
}
