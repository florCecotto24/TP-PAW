package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.net.URI;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Test;

class BinaryContentResponsesTest {

    private static final URI RECEIPT = URI.create("/paw-2026a-08/api/reservations/7/payment-receipt");

    @Test
    void testAStoredFileIsCreatedAtItsUri() {
        // 1.Arrange / 2.Act
        final Response response = BinaryContentResponses.stored(true, RECEIPT);

        // 3.Assert
        assertEquals(RECEIPT, response.getLocation());
    }

    @Test
    void testAReplacedFileAnswersNoContent() {
        // 1.Arrange / 2.Act
        final Response response = BinaryContentResponses.stored(false, RECEIPT);

        // 3.Assert
        assertEquals(204, response.getStatus());
        assertNull(response.getLocation());
    }

    @Test
    void testTheFallbackNameCarriesTheExtensionOfItsType() {
        // 1.Arrange / 2.Act
        final String name = BinaryContentResponses.fallbackFileName("refund-receipt", "image/jpeg");

        // 3.Assert
        assertEquals("refund-receipt.jpg", name);
    }
}
