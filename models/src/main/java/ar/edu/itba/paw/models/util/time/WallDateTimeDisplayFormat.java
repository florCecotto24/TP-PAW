package ar.edu.itba.paw.models.util.time;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Format for dates/times for UI and emails: Argentina wall-clock, without seconds, pattern according to language.
 */
public final class WallDateTimeDisplayFormat {

    private static final DateTimeFormatter ES_WALL = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter EN_WALL = DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a", Locale.ENGLISH);


    private WallDateTimeDisplayFormat() {
    }
    public static String formatUtcAsWallLocalNoSeconds(final OffsetDateTime utc, final Locale locale) {
        if (utc == null) {
            return "";
        }
        final LocalDateTime wall = utc.atZoneSameInstant(AppTimezone.WALL_ZONE).toLocalDateTime();
        return formatWallLocalNoSeconds(wall, locale);
    }

    public static String formatWallLocalNoSeconds(final LocalDateTime wallLocal, final Locale locale) {
        if (wallLocal == null) {
            return "";
        }
        return formatterFor(locale).format(wallLocal);
    }

    private static DateTimeFormatter formatterFor(final Locale locale) {
        final Locale l = locale != null ? locale : Locale.ENGLISH;
        if ("es".equalsIgnoreCase(l.getLanguage())) {
            return ES_WALL;
        }
        return EN_WALL.withLocale(Locale.ENGLISH);
    }
}
