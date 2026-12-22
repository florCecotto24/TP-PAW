package ar.edu.itba.paw.services.car;


import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;

/**
 * Bookable-day calendar derivations extracted out of the monolithic availability service.
 * Implementations are read-only and joined to the caller's transaction when one is active.
 */
public interface CarAvailabilityCalendarService {

    /**
     * Batch variant of the rider date-picker check: {@code true} when
     * {@link #getBookableSegmentsForRiderDatePickerByCar} would return a non-empty list
     * (pickup lead + blocking reservations applied).
     */
    Map<Long, Boolean> hasRiderBookableSegmentsByCarIds(Collection<Long> carIds, Instant now);

    /**
     * Rider-facing bookable wall-day segments for the car, whatever its status (pickup lead + blocking applied).
     * None while its model waits for approval.
     * {@code from} and
     * {@code until} may be null; with them, only the segments that share a day with that range, each one whole.
     */
    List<BookableSegmentProjection> getBookableSegmentsForRiderDatePickerByCar(
            long carId, LocalDate from, LocalDate until, Instant now);

    /**
     * Every offered wall-day segment for the car, for the owner's calendar: reserved days and days inside the
     * pickup lead included. Same range rule as {@link #getBookableSegmentsForRiderDatePickerByCar}.
     */
    List<BookableSegmentProjection> getOfferedSegmentsByCar(long carId, LocalDate from, LocalDate until);
}
