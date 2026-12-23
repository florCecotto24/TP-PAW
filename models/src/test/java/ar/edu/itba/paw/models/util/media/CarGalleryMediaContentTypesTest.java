package ar.edu.itba.paw.models.util.media;

import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CarGalleryMediaContentTypesTest {

    private static final byte[] MP4 = {0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'};
    private static final byte[] QUICKTIME = {0, 0, 0, 0x14, 'f', 't', 'y', 'p', 'q', 't', ' ', ' '};
    private static final byte[] HTML = "<html><script></script>".getBytes();

    @Test
    void testDetectVideoContentTypeReadsTheTypeFromTheBytes() {
        // 1.Arrange / 2.Act
        final Optional<String> detected = CarGalleryMediaContentTypes.detectVideoContentType("video/mp4", QUICKTIME);

        // 3.Assert
        Assertions.assertEquals(Optional.of("video/quicktime"), detected);
    }

    @Test
    void testDetectVideoContentTypeAcceptsAGenericDeclaredType() {
        // 1.Arrange / 2.Act
        final Optional<String> detected = CarGalleryMediaContentTypes.detectVideoContentType("application/octet-stream", MP4);

        // 3.Assert
        Assertions.assertEquals(Optional.of("video/mp4"), detected);
    }

    @Test
    void testDetectVideoContentTypeRejectsANonVideoDeclaredType() {
        // 1.Arrange / 2.Act
        final Optional<String> detected = CarGalleryMediaContentTypes.detectVideoContentType("text/html", MP4);

        // 3.Assert
        Assertions.assertTrue(detected.isEmpty());
    }

    @Test
    void testDetectVideoContentTypeRejectsMarkupDeclaredAsVideo() {
        // 1.Arrange / 2.Act
        final Optional<String> detected = CarGalleryMediaContentTypes.detectVideoContentType("video/mp4", HTML);

        // 3.Assert
        Assertions.assertTrue(detected.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"video/mp4, clip.mp4, true", "application/octet-stream, clip.mov, true",
            "text/html, page.mp4, false", "video/x-msvideo, clip.avi, false"})
    void testIsDeclaredVideo(final String contentType, final String fileName, final boolean expected) {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertEquals(expected, CarGalleryMediaContentTypes.isDeclaredVideo(contentType, fileName));
    }

    @ParameterizedTest
    @CsvSource({"image/png, true", "video/webm, true", "video/quicktime, true",
            "text/html, false", "application/javascript, false", "image/svg+xml, false"})
    void testIsServableInline(final String contentType, final boolean expected) {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertEquals(expected, CarGalleryMediaContentTypes.isServableInline(contentType));
    }
}
