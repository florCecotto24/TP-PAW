package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.ws.rs.BadRequestException;

import org.junit.jupiter.api.Assertions;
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

    @Test
    void testAnAbsentFilterHasNoId() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertNull(RestUriPaths.optionalId(null, "users"));
    }

    @Test
    void testAFilterUrnGivesTheIdOfItsCollection() {
        // 1.Arrange
        final String messageUri = "http://localhost/api/reservations/9/messages/33";

        // 2.Act
        final Long id = RestUriPaths.optionalId(messageUri, "messages");

        // 3.Assert
        assertEquals(33L, id);
    }

    @Test
    void testAFilterUrnOfAnotherCollectionIsABadRequest() {
        // 1.Arrange / 2.Act / 3.Assert — ?owner= with a car URN
        assertThrows(BadRequestException.class, () -> RestUriPaths.optionalId("/cars/5", "users"));
    }
}
