package ar.edu.itba.paw.models.util.media;

import java.awt.image.BufferedImage;
import java.io.IOException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ExifOrientationTest {

    @Test
    void testReadsTheOrientationOfABigEndianExif() throws IOException {
        // 1. Arrange
        final byte[] jpeg = ImageResizerTest.withExifOrientation(ImageResizerTest.jpeg(40, 20), 6, false);

        // 2. Act
        final int orientation = ExifOrientation.read(jpeg);

        // 3. Assert
        Assertions.assertEquals(6, orientation);
    }

    @Test
    void testReadsTheOrientationOfALittleEndianExif() throws IOException {
        // 1. Arrange
        final byte[] jpeg = ImageResizerTest.withExifOrientation(ImageResizerTest.jpeg(40, 20), 8, true);

        // 2. Act
        final int orientation = ExifOrientation.read(jpeg);

        // 3. Assert
        Assertions.assertEquals(8, orientation);
    }

    @Test
    void testAJpegWithoutExifIsNormal() throws IOException {
        // 1. Arrange
        final byte[] jpeg = ImageResizerTest.jpeg(40, 20);

        // 2. Act
        final int orientation = ExifOrientation.read(jpeg);

        // 3. Assert
        Assertions.assertEquals(ExifOrientation.NORMAL, orientation);
    }

    @Test
    void testAPngIsNormal() throws IOException {
        // 1. Arrange
        final byte[] png = ImageResizerTest.encode(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png");

        // 2. Act
        final int orientation = ExifOrientation.read(png);

        // 3. Assert
        Assertions.assertEquals(ExifOrientation.NORMAL, orientation);
    }

    @Test
    void testATruncatedExifIsNormal() {
        // 1. Arrange — SOI + an APP1 that claims more bytes than the file has
        final byte[] broken = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE1, 0x10, 0x00, 'E', 'x', 'i', 'f'};

        // 2. Act
        final int orientation = ExifOrientation.read(broken);

        // 3. Assert
        Assertions.assertEquals(ExifOrientation.NORMAL, orientation);
    }

    @Test
    void testOrientationEightTurnsTheImageCounterclockwise() {
        // 1. Arrange — a 2x1 image: left pixel red, right pixel blue
        final BufferedImage image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xFF0000);
        image.setRGB(1, 0, 0x0000FF);

        // 2. Act
        final BufferedImage turned = ExifOrientation.apply(image, 8);

        // 3. Assert — 90° counterclockwise: the right (blue) pixel ends on top
        Assertions.assertEquals(0x0000FF, turned.getRGB(0, 0) & 0xFFFFFF);
    }

    @Test
    void testOrientationSixTurnsTheImageClockwise() {
        // 1. Arrange — a 2x1 image: left pixel red, right pixel blue
        final BufferedImage image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0xFF0000);
        image.setRGB(1, 0, 0x0000FF);

        // 2. Act
        final BufferedImage turned = ExifOrientation.apply(image, 6);

        // 3. Assert — 90° clockwise: the left (red) pixel ends on top
        Assertions.assertEquals(0xFF0000, turned.getRGB(0, 0) & 0xFFFFFF);
    }
}
