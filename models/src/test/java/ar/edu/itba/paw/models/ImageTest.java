package ar.edu.itba.paw.models;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import ar.edu.itba.paw.models.domain.file.Image;

public class ImageTest {

    @ParameterizedTest
    @ValueSource(strings = {"image/png", "IMAGE/JPEG", " image/webp "})
    public void testIsImageContentTypeAcceptsCommonImageTypes(final String contentType) {
        // 1.Arrange / 2.Act
        final boolean image = Image.isImageContentType(contentType);

        // 3.Assert
        Assertions.assertTrue(image);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "text/plain", "application/pdf", "image"})
    public void testIsImageContentTypeRejectsNonImageOrBlank(final String contentType) {
        // 1.Arrange / 2.Act
        final boolean image = Image.isImageContentType(contentType);

        // 3.Assert
        Assertions.assertFalse(image);
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/svg+xml", "IMAGE/SVG+XML"})
    public void testIsImageContentTypeRejectsScriptableSvg(final String contentType) {
        // 1.Arrange / 2.Act
        final boolean image = Image.isImageContentType(contentType);

        // 3.Assert — SVG is XML that can carry <script>; serving it inline is a stored-XSS vector.
        Assertions.assertFalse(image);
    }
}
