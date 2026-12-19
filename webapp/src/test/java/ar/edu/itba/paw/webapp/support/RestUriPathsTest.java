package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RestUriPathsTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "http://localhost/api/cars/5 6",
            "http://localhost/api/cars/5%",
            "http://",
            "mailto:a://cars/5",
            "/cars/5 6",
            " "
    })
    void testAMalformedUriIsABadRequest(final String uri) {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class, () -> RestUriPaths.parseCarId(uri));
    }

    @Test
    void testAnAbsoluteUriGivesItsId() {
        // 1.Arrange
        final String uri = "http://localhost/api/cars/5?month=2026-09";

        // 2.Act
        final long carId = RestUriPaths.parseCarId(uri);

        // 3.Assert
        assertEquals(5L, carId);
    }
}
