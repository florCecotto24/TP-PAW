package ar.edu.itba.paw.models;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.file.ImageSize;

public class ImageSizeTest {

    @Test
    public void testFromStringReadsTheQueryParamValue() {
        // 1. Arrange
        final String value = "thumb";

        // 2. Act
        final ImageSize size = ImageSize.fromString(value);

        // 3. Assert
        Assertions.assertEquals(ImageSize.THUMB, size);
    }

    @Test
    public void testFromStringIgnoresCase() {
        // 1. Arrange
        final String value = "MEDIUM";

        // 2. Act
        final ImageSize size = ImageSize.fromString(value);

        // 3. Assert
        Assertions.assertEquals(ImageSize.MEDIUM, size);
    }

    @Test
    public void testFromStringRejectsAnUnknownSize() {
        // 1. Arrange
        final String value = "huge";

        // 2. Act / 3. Assert — Jersey turns this into a 400 for the query param
        Assertions.assertThrows(IllegalArgumentException.class, () -> ImageSize.fromString(value));
    }
}
