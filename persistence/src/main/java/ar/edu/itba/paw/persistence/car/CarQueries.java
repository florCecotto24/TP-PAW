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
    static final String CANCELLED_BY_PARTICIPANT_STATUS_CSV = quotedEnumCsv(
            Reservation.Status.CANCELLED_BY_OWNER, Reservation.Status.CANCELLED_BY_RIDER);
    static String enumDbValue(final Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
    static String quotedEnumCsv(final Enum<?>... values) {
        return Arrays.stream(values)
                .map(CarQueries::enumDbValue)
                .map(s -> "'" + s + "'")
                .collect(Collectors.joining(", "));
    }
    static String escapeLike(final String raw) {
        return raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
    static BigDecimal toBigDecimal(final Object value) {
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        return new BigDecimal(value.toString());
    }

    private CarQueries() {
    }
}
