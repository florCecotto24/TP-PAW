package ar.edu.itba.paw.persistence.car;

import ar.edu.itba.paw.models.domain.car.CarAvailability;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.dto.Page;

/** Wall-calendar availability segments attached to a car. */
public interface CarAvailabilityDao {

    /** Single availability row by id, when present. */
    Optional<CarAvailability> findById(long availabilityId);

    /**
     * The single availability row that is effective for {@code day} on a car: the one whose
     * {@code [start_date, end_date]} contains {@code day} with the most recent {@code createdAt}
     * (ties broken by id desc). When the effective row has {@link CarAvailability.Kind#WITHDRAWN},
     * the day is not bookable; otherwise its {@code dayPrice} is the effective price.
     *
     * @return the effective row, or empty when no row covers {@code day}.
     */
    Optional<CarAvailability> findEffectiveForDayByCar(long carId, LocalDate day);

    /**
     * All availability rows for {@code carId} whose window overlaps {@code [from, to]}. The caller is
     * expected to resolve the "winner" per day in memory by ordering by {@code createdAt} desc.
     *
     * <p>The rows have the values the database has now, even those the request had loaded: a booking reads them
     * again once it has locked the car, and the owner may have changed them while it waited.</p>
     */
    List<CarAvailability> findOverlappingRangeByCar(long carId, LocalDate from, LocalDate to);

    /** Changes a row in place, keeping its id and {@code createdAt}. Empty when it does not exist. */
    Optional<CarAvailability> update(
            long availabilityId,
            LocalDate startInclusive,
            LocalDate endInclusive,
            BigDecimal dayPrice,
            String startPointStreet,
            String startPointNumber,
            Long neighborhoodId,
            LocalTime checkInTime,
            LocalTime checkOutTime);

    /**
     * Inserts a fully-specified row bound to a {@code car_id} only. Used by the car-centric publish/edit
     * flow which needs to lay down both {@code OFFERED} and {@code WITHDRAWN} rows with explicit
     * per-row pricing/location/time settings.
     */
    CarAvailability createFullForCar(
            long carId,
            LocalDate startInclusive,
            LocalDate endInclusive,
            BigDecimal dayPrice,
            String startPointStreet,
            String startPointNumber,
            Long neighborhoodId,
            LocalTime checkInTime,
            LocalTime checkOutTime,
            CarAvailability.Kind kind);

    /**
     * The offered rows of the car that still decide at least one day, ordered by start date. {@code from} and
     * {@code until} may be null; with them, only the rows whose window shares a day with that range.
     */
    Page<CarAvailability> findCurrentByCar(long carId, LocalDate from, LocalDate until, int page, int pageSize);

    /** The row, when {@link #findCurrentByCar} would list it. */
    Optional<CarAvailability> findCurrentById(long carId, long availabilityId);

    /**
     * {@link #findCurrentById} with the values the database has now. For a write that has just locked the car:
     * the request may have loaded the row before the lock, and another write may have changed it since.
     */
    Optional<CarAvailability> reloadCurrentById(long carId, long availabilityId);

    /** Deletes the row, if it exists. A row that a reservation references cannot be deleted. */
    void delete(long availabilityId);

    /** All availability segments for the car (typically ordered by start date ascending). */
    List<CarAvailability> findByCarId(long carId);

    /**
     * Availability rows for the given car ids whose window reaches {@code minEndDate} or later.
     * When {@code minEndDate} is {@code null}, every row for those cars is returned.
     */
    List<CarAvailability> findByCarIdsEndingOnOrAfter(Collection<Long> carIds, LocalDate minEndDate);

    /**
     * "From" price of each given car: the lowest day price among its {@link CarAvailability.Kind#OFFERED OFFERED}
     * rows that still decide some day from today on (wall zone). Expired rows and rows fully covered by newer ones
     * do not count. Cars without such a row are absent from the returned map.
     */
    Map<Long, BigDecimal> findMinOfferedDayPriceByCarIds(Collection<Long> carIds);
}
