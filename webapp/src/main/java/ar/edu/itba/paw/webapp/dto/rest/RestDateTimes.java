package ar.edu.itba.paw.webapp.dto.rest;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * The one text of a date-time in the API: ISO 8601 in UTC, down to the millisecond. An entity just created has
 * the zone and the precision of the clock, and one read from the database those of the driver: without this, the
 * same date would change between the {@code 201} and the {@code GET} of its {@code Location}.
 */
final class RestDateTimes {

    private RestDateTimes() {
    }

    static String format(final OffsetDateTime dateTime) {
        return dateTime == null
                ? null
                : DateTimeFormatter.ISO_INSTANT.format(dateTime.toInstant().truncatedTo(ChronoUnit.MILLIS));
    }
}
