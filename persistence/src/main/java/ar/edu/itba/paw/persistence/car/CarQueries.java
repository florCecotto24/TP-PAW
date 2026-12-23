package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** Native SQL fragments and helpers shared by the car DAOs of this package. */
final class CarQueries {

    /**
     * Hides cars whose owner has the {@code blocked} flag set from every public/browse query
     * (catalog, search, similar, market insight). Inserted right after {@code FROM cars c}.
     * Owners stay able to see their own listings via separate owner-hub queries.
     */
    static final String OWNER_NOT_BLOCKED_JOIN =
            "INNER JOIN users u ON u.id = c.owner_id AND u.blocked = FALSE ";

    // String constants derived from the entity enums via name().toLowerCase() so that renaming a
    // Car.Status / Reservation.Status / CarAvailability.Kind value forces a compile-time update of
    // every native query that references it (rather than letting a stale 'active' / 'offered'
    // literal silently match nothing). Mirrors the StatusConverter / KindConverter persistence
    // contract: enum name lower-cased is what hits the database.
    static final String STATUS_ACTIVE = enumDbValue(Car.Status.ACTIVE);
    static final String KIND_OFFERED = enumDbValue(CarAvailability.Kind.OFFERED);
    static final String ACTIVE_RESERVATION_STATUS_CSV = quotedEnumCsv(
            Reservation.Status.PENDING, Reservation.Status.ACCEPTED, Reservation.Status.STARTED);
    static final String REFUND_ELIGIBLE_CANCELLED_STATUS_CSV = quotedEnumCsv(
            Arrays.stream(Reservation.Status.values())
                    .filter(Reservation.Status::mayOweRefund)
                    .toArray(Reservation.Status[]::new));
    static String enumDbValue(final Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
    static String quotedEnumCsv(final Enum<?>... values) {
        return Arrays.stream(values)
                .map(CarQueries::enumDbValue)
                .map(s -> "'" + s + "'")
                .collect(Collectors.joining(", "));
    }
    static BigDecimal toBigDecimal(final Object value) {
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        return new BigDecimal(value.toString());
    }

    /**
     * True when the {@code car_availability} row {@code alias} decides some day from {@code :notBeforeParam} on (any day
     * when it is null): it covers the day and no newer row of the car does ({@link CarAvailability#NEWEST_FIRST}). The
     * first day it decides is its first candidate day or the day after a newer row ends, so only those are checked.
     */
    static String decidesSomeDay(final String alias, final String notBeforeParam) {
        final String over = alias + "_over";
        final String edge = alias + "_edge";
        final String afterEdge = alias + "_after_edge";
        final boolean anyDay = notBeforeParam == null;
        return "(" + (anyDay ? "" : alias + ".end_date >= :" + notBeforeParam + " AND ")
                + "(NOT EXISTS (SELECT 1 FROM car_availability " + over + " WHERE " + isNewerRowOfSameCar(over, alias)
                + " AND " + (anyDay
                        ? over + ".start_date <= " + alias + ".start_date"
                        : "(" + over + ".start_date <= " + alias + ".start_date OR "
                                + over + ".start_date <= :" + notBeforeParam + ")")
                + " AND " + over + ".end_date >= " + alias + ".start_date"
                + (anyDay ? "" : " AND " + over + ".end_date >= :" + notBeforeParam)
                + ") OR EXISTS (SELECT 1 FROM car_availability " + edge + " WHERE " + isNewerRowOfSameCar(edge, alias)
                + " AND " + edge + ".end_date >= " + alias + ".start_date"
                + (anyDay ? "" : " AND " + edge + ".end_date >= :" + notBeforeParam)
                + " AND " + edge + ".end_date < " + alias + ".end_date"
                + " AND NOT EXISTS (SELECT 1 FROM car_availability " + afterEdge
                + " WHERE " + isNewerRowOfSameCar(afterEdge, alias)
                + " AND " + covers(afterEdge, dayAfter(edge)) + "))))";
    }

    /** Derived table {@code (car_id, min_price)} with the "from" price of each car: only rows that decide a day from then on. */
    static String fromPrices(final String notBeforeParam) {
        return "(SELECT priced.car_id, MIN(priced.day_price) AS min_price FROM car_availability priced "
                + "WHERE priced.kind = '" + KIND_OFFERED + "' AND " + decidesSomeDay("priced", notBeforeParam)
                + " GROUP BY priced.car_id)";
    }

    /**
     * True when a new reservation of car {@code c} can take every day from {@code firstDay} to {@code lastDay} (SQL
     * expressions): each day is offered and, since a booking names one availability, a single offered row spans them all.
     */
    static String canBookEveryDay(final String firstDay, final String lastDay) {
        return "(EXISTS (SELECT 1 FROM car_availability whole WHERE whole.car_id = c.id AND whole.kind = '" + KIND_OFFERED
                + "' AND whole.start_date <= " + firstDay + " AND whole.end_date >= " + lastDay + ") "
                + "AND " + isOfferedDay(firstDay)
                + " AND NOT EXISTS (" + daysWhereTheDecidingRowMayChange(firstDay, lastDay, "NOT ") + "))";
    }

    /** True when car {@code c} offers at least one day from {@code firstDay} to {@code lastDay} (SQL expressions). */
    static String offersSomeDay(final String firstDay, final String lastDay) {
        return "(" + isOfferedDay(firstDay)
                + " OR EXISTS (" + daysWhereTheDecidingRowMayChange(firstDay, lastDay, "") + "))";
    }

    /** Between two row edges the same row decides every day, so checking the days right at the edges checks them all. */
    private static String daysWhereTheDecidingRowMayChange(
            final String firstDay, final String lastDay, final String negation) {
        return "SELECT 1 FROM car_availability turn WHERE turn.car_id = c.id AND ("
                + "(turn.start_date > " + firstDay + " AND turn.start_date <= " + lastDay
                + " AND " + negation + isOfferedDay("turn.start_date") + ") "
                + "OR (turn.end_date >= " + firstDay + " AND turn.end_date < " + lastDay
                + " AND " + negation + isOfferedDay(dayAfter("turn")) + "))";
    }

    private static String isOfferedDay(final String day) {
        return "EXISTS (SELECT 1 FROM car_availability decider WHERE decider.car_id = c.id "
                + "AND decider.kind = '" + KIND_OFFERED + "' AND " + covers("decider", day)
                + " AND NOT EXISTS (SELECT 1 FROM car_availability decider_over WHERE "
                + isNewerRowOfSameCar("decider_over", "decider") + " AND " + covers("decider_over", day) + "))";
    }

    private static String isNewerRowOfSameCar(final String newer, final String row) {
        return newer + ".car_id = " + row + ".car_id AND (" + newer + ".created_at > " + row + ".created_at OR ("
                + newer + ".created_at = " + row + ".created_at AND " + newer + ".id > " + row + ".id))";
    }

    private static String covers(final String row, final String day) {
        return row + ".start_date <= " + day + " AND " + row + ".end_date >= " + day;
    }

    private static String dayAfter(final String row) {
        return "(" + row + ".end_date + INTERVAL '1' DAY)";
    }

    private CarQueries() {
    }
}
