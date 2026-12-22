package ar.edu.itba.paw.models.util.time;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class WallDateTimeParsingTest {

    @Test
    void testParseWallLocalDateTimeToUtcMapsArgentinaWallTime() {
        // 1.Arrange
        final String input = "2026-05-03T10:00";
        final OffsetDateTime expected = LocalDateTime.of(2026, 5, 3, 10, 0)
                .atZone(AppTimezone.WALL_ZONE)
                .toInstant()
                .atOffset(ZoneOffset.UTC);

        // 2.Act
        final OffsetDateTime actual = WallDateTimeParsing.parseWallLocalDateTimeToUtc(input);

        // 3.Assert
        Assertions.assertEquals(expected, actual);
        Assertions.assertEquals(ZoneOffset.UTC, actual.getOffset());
    }

    @Test
    void testParseWallLocalDateTimeToUtcTrimsWhitespace() {
        // 1.Arrange
        final String input = "  2026-05-03T10:00  ";

        // 2.Act
        final OffsetDateTime actual = WallDateTimeParsing.parseWallLocalDateTimeToUtc(input);

        // 3.Assert
        Assertions.assertEquals(2026, actual.getYear());
        Assertions.assertEquals(5, actual.getMonthValue());
        Assertions.assertEquals(3, actual.getDayOfMonth());
    }

    @Test
    void testParseWallLocalDateTimeToUtcThrowsOnInvalidValue() {
        // 1.Arrange
        final String input = "not-a-date";

        // 2.Act / 3.Assert
        Assertions.assertThrows(DateTimeParseException.class,
                () -> WallDateTimeParsing.parseWallLocalDateTimeToUtc(input));
    }
}
