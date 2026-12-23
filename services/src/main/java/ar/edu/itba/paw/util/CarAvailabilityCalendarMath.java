package ar.edu.itba.paw.util;


import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;

/**
 * Stateless calendar math used by {@code CarAvailabilityServiceImpl}: range subtraction,
 * adjacent-day merging, identical-projection collapsing, and the wall-day pickup-lead clip.
 *
 * Extracted to a utility class so the orchestrating service can stay focused on transaction
 * boundaries + DAO/policy coordination, keeping its line count under the per-service budget.
 */
public final class CarAvailabilityCalendarMath {

    private CarAvailabilityCalendarMath() { }

    /** Every day of {@code [start, end]}, in a mutable set the caller may narrow down. */
    public static SortedSet<LocalDate> daysBetween(final LocalDate start, final LocalDate end) {
        final SortedSet<LocalDate> days = new TreeSet<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            days.add(day);
        }
        return days;
    }

    /** Rejects a range that ends before it starts; either end may be null (open). */
    public static void requireOrderedRange(final LocalDate from, final LocalDate until) {
        if (from != null && until != null && until.isBefore(from)) {
            throw new CarValidationException(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER);
        }
    }

    /** The segments that share a day with {@code [from, until]}, whole; either end may be null (open). */
    public static List<BookableSegmentProjection> segmentsTouchingRange(
            final List<BookableSegmentProjection> segments, final LocalDate from, final LocalDate until) {
        return segments.stream()
                .filter(segment -> from == null || !segment.getTo().isBefore(from))
                .filter(segment -> until == null || !segment.getFrom().isAfter(until))
                .toList();
    }

    /** The runs of consecutive days in {@code days}, as inclusive ranges ordered by start. */
    public static List<DateRange> contiguousRanges(final SortedSet<LocalDate> days) {
        final List<DateRange> ranges = new ArrayList<>();
        for (final AvailabilityPeriod period : mergeAdjacentWallDaysToPeriods(days)) {
            ranges.add(new DateRange(period.getStartInclusive(), period.getEndInclusive()));
        }
        return ranges;
    }

    /**
     * Compresses a sorted set of bookable wall days into a list of contiguous
     * {@link AvailabilityPeriod} ranges.
     */
    public static List<AvailabilityPeriod> mergeAdjacentWallDaysToPeriods(final SortedSet<LocalDate> days) {
        if (days.isEmpty()) {
            return List.of();
        }
        final List<AvailabilityPeriod> out = new ArrayList<>();
        LocalDate segStart = null;
        LocalDate prev = null;
        for (final LocalDate d : days) {
            if (segStart == null) {
                segStart = d;
                prev = d;
            } else if (d.equals(prev.plusDays(1))) {
                prev = d;
            } else {
                out.add(new AvailabilityPeriod(segStart, prev));
                segStart = d;
                prev = d;
            }
        }
        out.add(new AvailabilityPeriod(segStart, prev));
        return List.copyOf(out);
    }

    /**
     * Merges contiguous single-day {@link BookableSegmentProjection}s whose full projection
     * (price + check-in/out time + public location + neighborhood) is identical. Separate
     * segments otherwise.
     */
    public static List<BookableSegmentProjection> mergeContiguousIdenticalProjections(
            final List<BookableSegmentProjection> singleDay) {
        if (singleDay.isEmpty()) {
            return List.of();
        }
        final List<BookableSegmentProjection> out = new ArrayList<>();
        BookableSegmentProjection cur = singleDay.get(0);
        for (int i = 1; i < singleDay.size(); i++) {
            final BookableSegmentProjection next = singleDay.get(i);
            final boolean contiguous = next.getFrom().equals(cur.getTo().plusDays(1));
            final boolean sameProjection = Objects.equals(cur.getDayPrice(), next.getDayPrice())
                    && Objects.equals(cur.getCheckInTime(), next.getCheckInTime())
                    && Objects.equals(cur.getCheckOutTime(), next.getCheckOutTime())
                    && cur.getPublicLocation().equals(next.getPublicLocation())
                    && Objects.equals(cur.getNeighborhoodId(), next.getNeighborhoodId())
                    && Objects.equals(cur.getAvailabilityId(), next.getAvailabilityId())
                    && Objects.equals(cur.getCarId(), next.getCarId());
            if (contiguous && sameProjection) {
                cur = new BookableSegmentProjection(
                        cur.getFrom(), next.getTo(),
                        cur.getDayPrice(), cur.getCheckInTime(),
                        cur.getCheckOutTime(), cur.getPublicLocation(),
                        cur.getNeighborhoodId(), cur.getAvailabilityId(), cur.getCarId());
            } else {
                out.add(cur);
                cur = next;
            }
        }
        out.add(cur);
        return List.copyOf(out);
    }

    /**
     * Walks each {@link BookableSegmentProjection} forward until it finds the first day whose
     * pickup-wall-instant is strictly after {@code minPickupExclusive}; trims everything before
     * that day. Drops the segment entirely when every day fails the check.
     */
    public static List<BookableSegmentProjection> clipSegmentsByPickupLead(
            final List<BookableSegmentProjection> merged,
            final ZoneId wallZone,
            final Instant minPickupExclusive) {
        if (merged.isEmpty()) {
            return List.of();
        }
        final List<BookableSegmentProjection> clipped = new ArrayList<>();
        for (final BookableSegmentProjection seg : merged) {
            final LocalTime pickup = seg.getCheckInTime() != null
                    ? seg.getCheckInTime()
                    : CarAvailability.DEFAULT_CHECK_IN_TIME;
            LocalDate d = seg.getFrom();
            while (!d.isAfter(seg.getTo())) {
                final Instant pickupInstant = ZonedDateTime.of(d, pickup, wallZone).toInstant();
                if (pickupInstant.isAfter(minPickupExclusive)) {
                    if (d.equals(seg.getFrom())) {
                        clipped.add(seg);
                    } else {
                        clipped.add(new BookableSegmentProjection(
                                d, seg.getTo(),
                                seg.getDayPrice(), seg.getCheckInTime(),
                                seg.getCheckOutTime(), seg.getPublicLocation(),
                                seg.getNeighborhoodId(), seg.getAvailabilityId(), seg.getCarId()));
                    }
                    break;
                }
                d = d.plusDays(1);
            }
        }
        return List.copyOf(clipped);
    }

    /**
     * Throws {@link CarValidationException} with {@link MessageKeys#CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD}
     * when {@code minDays} exceeds the length (inclusive) of any of the given periods.
     */
    public static void validateMinimumRentalDaysAgainstPeriods(
            final int minDays, final List<AvailabilityPeriod> periods) {
        for (final AvailabilityPeriod period : periods) {
            final long periodLength = ChronoUnit.DAYS.between(
                    period.getStartInclusive(), period.getEndInclusive()) + 1;
            if (minDays > periodLength) {
                throw new CarValidationException(
                        MessageKeys.CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD,
                        new Object[]{minDays});
            }
        }
    }

    /** Inclusive day range carrier; lighter than {@link AvailabilityPeriod} and value-typed. */
    public static final class DateRange {
        private final LocalDate start;
        private final LocalDate end;

        public DateRange(final LocalDate start, final LocalDate end) {
            this.start = start;
            this.end = end;
        }

        public LocalDate start() {
            return start;
        }

        public LocalDate end() {
            return end;
        }
    }
}
