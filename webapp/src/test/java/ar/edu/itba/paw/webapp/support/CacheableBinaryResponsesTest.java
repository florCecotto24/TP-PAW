package ar.edu.itba.paw.webapp.support;

import java.util.List;

import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Variant;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import ar.edu.itba.paw.models.dto.file.BinaryContent;

class CacheableBinaryResponsesTest {

    private final Request request = Mockito.mock(Request.class);

    private void givenAccepted(final String type) {
        final List<Variant> variants = Variant.mediaTypes(MediaType.valueOf(type)).build();
        Mockito.when(request.selectVariant(variants)).thenReturn(variants.get(0));
    }

    @Test
    void testOfServesAnImageInlineWithItsType() {
        // 1.Arrange
        final BinaryContent png = new BinaryContent(new byte[] {(byte) 0x89, 'P', 'N', 'G'}, "image/png", "car.png");
        givenAccepted("image/png");

        // 2.Act
        final Response response = CacheableBinaryResponses.of(request, png);

        // 3.Assert
        Assertions.assertEquals("image/png", response.getMediaType().toString());
    }

    @Test
    void testOfDoesNotServeAnImageAsAnAttachment() {
        // 1.Arrange
        final BinaryContent png = new BinaryContent(new byte[] {(byte) 0x89, 'P', 'N', 'G'}, "image/png", "car.png");
        givenAccepted("image/png");

        // 2.Act
        final Response response = CacheableBinaryResponses.of(request, png);

        // 3.Assert
        Assertions.assertNull(response.getHeaderString("Content-Disposition"));
    }

    @Test
    void testOfServesAStoredPageAsAGenericBinary() {
        // 1.Arrange
        final BinaryContent page = new BinaryContent("<script></script>".getBytes(), "text/html", "page.mp4");
        givenAccepted("application/octet-stream");

        // 2.Act
        final Response response = CacheableBinaryResponses.of(request, page);

        // 3.Assert
        Assertions.assertEquals("application/octet-stream", response.getMediaType().toString());
    }

    @Test
    void testOfServesAStoredPageAsAnAttachment() {
        // 1.Arrange
        final BinaryContent page = new BinaryContent("<script></script>".getBytes(), "text/html", "page.mp4");
        givenAccepted("application/octet-stream");

        // 2.Act
        final Response response = CacheableBinaryResponses.of(request, page);

        // 3.Assert
        Assertions.assertTrue(response.getHeaderString("Content-Disposition").startsWith("attachment"));
    }
}
