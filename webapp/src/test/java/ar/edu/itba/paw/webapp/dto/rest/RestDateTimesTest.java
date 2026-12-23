package ar.edu.itba.paw.webapp.dto.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RestDateTimesTest {

    @ParameterizedTest
    @CsvSource({
        "2026-12-23T13:23:04.926415244Z, 2026-12-23T13:23:04.926Z",
        "2026-12-23T10:23:04.926415-03:00, 2026-12-23T13:23:04.926Z",
        "2026-12-28T10:00:00-03:00, 2026-12-28T13:00:00Z"
    })
    void testTheSameInstantIsAlwaysTheSameText(final String dateTime, final String expected) {
        // 1.Arrange
        final OffsetDateTime value = OffsetDateTime.parse(dateTime);

        // 2.Act
        final String text = RestDateTimes.format(value);

        // 3.Assert
        assertEquals(expected, text);
    }

    @Test
    void testAnAbsentDateStaysAbsent() {
        // 2.Act / 3.Assert
        assertNull(RestDateTimes.format(null));
    }
}
