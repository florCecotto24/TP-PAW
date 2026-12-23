package ar.edu.itba.paw.webapp.support;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import ar.edu.itba.paw.models.util.time.WallDateTimeParsing;

/** Normalizes openapi ISO date-times into wall-local strings understood by reservation services. */
public final class ReservationRestDateTimes {

    private ReservationRestDateTimes() {
    }

    public static String toWallLocalInput(final String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        final String trimmed = raw.trim();
        try {
            return WallDateTimeParsing.formatUtcAsClientWallDateTimeInput(OffsetDateTime.parse(trimmed));
        } catch (final DateTimeException ignored) {
            // fall through
        }
        try {
            return WallDateTimeParsing.formatUtcAsClientWallDateTimeInput(
                    Instant.parse(trimmed).atOffset(ZoneOffset.UTC));
        } catch (final DateTimeException ignored) {
            // Not an instant, or one out of the range of the wall zone: the service rejects it as it is.
            return trimmed;
        }
    }
}
