package ar.edu.itba.paw.models.util.time;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Parses and formats wall-zone date/time strings from HTML inputs and maps instants to UTC using
 * {@link AppTimezone#WALL_ZONE}.
 */
public final class WallDateTimeParsing {

    private WallDateTimeParsing() {
    }

    /** Pattern for HTML {@code datetime-local} and search inputs (no seconds). */
    public static final String WALL_INPUT_DATE_TIME_PATTERN = "yyyy-MM-dd'T'HH:mm";

    public static final DateTimeFormatter WALL_INPUT_DATE_TIME = DateTimeFormatter.ofPattern(WALL_INPUT_DATE_TIME_PATTERN);

    /** Date-only filter input: ISO local date. */
    public static final DateTimeFormatter WALL_INPUT_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    /** Human-readable range labels in the car detail UI. */
    public static final DateTimeFormatter WALL_DISPLAY_DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    /** Day-only labels (listing availability windows). */
    public static final DateTimeFormatter WALL_DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Parses a wall-local date-time from forms (ISO-8601 local, typically {@code yyyy-MM-ddTHH:mm}) to UTC.
     *
     * @throws DateTimeParseException if the value is not a valid local date-time
     */
    public static OffsetDateTime parseWallLocalDateTimeToUtc(final String value) {
        final LocalDateTime localDateTime = LocalDateTime.parse(value.trim());
        return localDateTime.atZone(AppTimezone.WALL_ZONE).toInstant().atOffset(ZoneOffset.UTC);
    }

    /**
     * Inverse of {@link #parseWallLocalDateTimeToUtc(String)}: renders a UTC instant back into
     * the {@link #WALL_INPUT_DATE_TIME_PATTERN} string in the application wall zone.
     *
     * @return empty string when {@code utc} is null
     */
    public static String formatUtcAsClientWallDateTimeInput(final OffsetDateTime utc) {
        if (utc == null) {
            return "";
        }
        return WALL_INPUT_DATE_TIME.format(utc.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDateTime());
    }
}
