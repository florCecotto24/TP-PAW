package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import javax.ws.rs.BadRequestException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ar.edu.itba.paw.exception.MessageKeys;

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

    @Test
    void testOptionalMessageIdReadsAMessageOfTheReservation() {
        // 1.Arrange / 2.Act
        final Long id = RestUriPaths.optionalMessageId(
                "http://localhost/paw-2026a-08/api/reservations/7/messages/33", 7L);

        // 3.Assert
        assertEquals(33L, id);
    }

    @Test
    void testOptionalMessageIdRejectsAMessageOfAnotherReservation() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class,
                () -> RestUriPaths.optionalMessageId("/api/reservations/8/messages/33", 7L));
    }

    @Test
    void testOptionalMessageIdRejectsTheReservationItself() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class,
                () -> RestUriPaths.optionalMessageId("/api/reservations/7", 7L));
    }

    @Test
    void testOptionalMessageIdIsNullWithoutTheFilter() {
        // 1.Arrange / 2.Act
        final Long id = RestUriPaths.optionalMessageId(null, 7L);

        // 3.Assert
        Assertions.assertNull(id);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/users/5/favorites/9", "/api/users/5/documents/identity"})
    void testAFilterUrnNestedUnderAnItemOfTheCollectionIsABadRequest(final String uri) {
        // 1.Arrange / 2.Act / 3.Assert — ?owner= with a URN below a user
        assertThrows(BadRequestException.class, () -> RestUriPaths.optionalId(uri, "users"));
    }

    @Test
    void testAnInvalidUriAnswersItsMessageKey() {
        // 1.Arrange / 2.Act
        final BadRequestException ex = assertThrows(BadRequestException.class,
                () -> RestUriPaths.parseCarId("/cars/5/pictures/2"));

        // 3.Assert
        assertEquals(MessageKeys.ERROR_INVALID_URI, ex.getMessage());
    }

    @Test
    void testParseAvailabilityUriReadsTheCarAndTheAvailability() {
        // 1.Arrange / 2.Act
        final RestUriPaths.CarAvailabilityIds ids =
                RestUriPaths.parseAvailabilityUri("http://localhost/paw-2026a-08/api/cars/4/availabilities/12");

        // 3.Assert
        assertEquals(new RestUriPaths.CarAvailabilityIds(4L, 12L), ids);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/cars/4", "/api/cars/4/availabilities", "/api/cars/4/availabilities/12/extra"})
    void testParseAvailabilityUriRejectsAnythingButAnAvailability(final String uri) {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class, () -> RestUriPaths.parseAvailabilityUri(uri));
    }

    @Test
    void testOptionalMessageIdRejectsAUrnNestedUnderTheMessage() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class,
                () -> RestUriPaths.optionalMessageId("/api/reservations/7/messages/33/attachment", 7L));
    }
}
