package ar.edu.itba.paw.models.util.media;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.file.ImageSize;

class ImageResizerTest {

    static byte[] jpeg(final int width, final int height) throws IOException {
        return encode(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpeg");
    }

    static byte[] encode(final BufferedImage image, final String format) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    /** {@code jpeg} with an EXIF APP1 segment carrying {@code orientation}, right after the SOI marker. */
    static byte[] withExifOrientation(final byte[] jpeg, final int orientation, final boolean littleEndian) {
        final byte[] tiff = littleEndian
                ? new byte[] {'I', 'I', 42, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0,
                        (byte) orientation, 0, 0, 0, 0, 0, 0, 0}
                : new byte[] {'M', 'M', 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1,
                        0, (byte) orientation, 0, 0, 0, 0, 0, 0};
        final byte[] header = {(byte) 0xFF, (byte) 0xE1, 0, (byte) (2 + 6 + tiff.length), 'E', 'x', 'i', 'f', 0, 0};
        final byte[] result = new byte[jpeg.length + header.length + tiff.length];
        System.arraycopy(jpeg, 0, result, 0, 2);
        System.arraycopy(header, 0, result, 2, header.length);
        System.arraycopy(tiff, 0, result, 2 + header.length, tiff.length);
        System.arraycopy(jpeg, 2, result, 2 + header.length + tiff.length, jpeg.length - 2);
        return result;
    }

    private static BufferedImage decode(final byte[] data) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(data));
    }

    @Test
    void testALargeImageGetsBothSizes() throws IOException {
        // 1. Arrange
        final byte[] original = jpeg(2000, 1000);

        // 2. Act
        final Map<ImageSize, ImageResizer.Resized> variants = ImageResizer.variantsOf(original);

        // 3. Assert
        Assertions.assertEquals(Set.of(ImageSize.THUMB, ImageSize.MEDIUM), variants.keySet());
    }

    @Test
    void testTheThumbFitsItsLongestSideInThreeHundredTwentyPixels() throws IOException {
        // 1. Arrange
        final byte[] original = jpeg(2000, 1000);

        // 2. Act
        final BufferedImage thumb = decode(ImageResizer.variantsOf(original).get(ImageSize.THUMB).data());

        // 3. Assert — proportions kept: 2000x1000 → 320x160
        Assertions.assertEquals(320, thumb.getWidth());
        Assertions.assertEquals(160, thumb.getHeight());
    }

    @Test
    void testTheMediumFitsItsLongestSideInOneThousandTwentyFourPixels() throws IOException {
        // 1. Arrange
        final byte[] original = jpeg(1000, 2000);

        // 2. Act
        final BufferedImage medium = decode(ImageResizer.variantsOf(original).get(ImageSize.MEDIUM).data());

        // 3. Assert
        Assertions.assertEquals(1024, medium.getHeight());
    }

    @Test
    void testAnOpaqueImageIsStoredAsJpeg() throws IOException {
        // 1. Arrange
        final byte[] original = jpeg(2000, 1000);

        // 2. Act
        final ImageResizer.Resized thumb = ImageResizer.variantsOf(original).get(ImageSize.THUMB);

        // 3. Assert
        Assertions.assertEquals("image/jpeg", thumb.contentType());
    }

    @Test
    void testATransparentImageKeepsItsTransparencyAsPng() throws IOException {
        // 1. Arrange
        final byte[] original = encode(new BufferedImage(800, 400, BufferedImage.TYPE_INT_ARGB), "png");

        // 2. Act
        final ImageResizer.Resized thumb = ImageResizer.variantsOf(original).get(ImageSize.THUMB);

        // 3. Assert
        Assertions.assertEquals("image/png", thumb.contentType());
    }

    @Test
    void testAnImageBetweenBothSizesOnlyGetsTheThumb() throws IOException {
        // 1. Arrange — 800 px fits in medium (1024) but not in thumb (320)
        final byte[] original = jpeg(800, 400);

        // 2. Act
        final Map<ImageSize, ImageResizer.Resized> variants = ImageResizer.variantsOf(original);

        // 3. Assert
        Assertions.assertEquals(Set.of(ImageSize.THUMB), variants.keySet());
    }

    @Test
    void testAnImageSmallerThanTheThumbGetsNoVariants() throws IOException {
        // 1. Arrange
        final byte[] original = jpeg(200, 100);

        // 2. Act
        final Map<ImageSize, ImageResizer.Resized> variants = ImageResizer.variantsOf(original);

        // 3. Assert — the original is served for every size
        Assertions.assertTrue(variants.isEmpty());
    }

    @Test
    void testBytesThatAreNotAnImageGetNoVariants() {
        // 1. Arrange — e.g. a format ImageIO cannot decode (AVIF) or a corrupt upload
        final byte[] original = {0x00, 0x00, 0x00, 0x1c, 'f', 't', 'y', 'p', 'a', 'v', 'i', 'f'};

        // 2. Act
        final Map<ImageSize, ImageResizer.Resized> variants = ImageResizer.variantsOf(original);

        // 3. Assert
        Assertions.assertTrue(variants.isEmpty());
    }

    @Test
    void testAPhotoTakenSidewaysIsTurnedUpright() throws IOException {
        // 1. Arrange — stored landscape with EXIF orientation 6 ("rotate 90° clockwise to display")
        final byte[] original = withExifOrientation(jpeg(800, 400), 6, false);

        // 2. Act
        final BufferedImage thumb = decode(ImageResizer.variantsOf(original).get(ImageSize.THUMB).data());

        // 3. Assert — displayed as portrait, like the browser shows the original
        Assertions.assertEquals(160, thumb.getWidth());
        Assertions.assertEquals(320, thumb.getHeight());
    }

    @Test
    void testAWebpImageIsServedWhole() throws IOException {
        // 1. Arrange — the JDK has no WebP decoder (and the third-party one needs too much heap)
        final byte[] original;
        try (InputStream in = ImageResizerTest.class.getResourceAsStream("/images/gradient-800x400.webp")) {
            original = in.readAllBytes();
        }

        // 2. Act
        final Map<ImageSize, ImageResizer.Resized> variants = ImageResizer.variantsOf(original);

        // 3. Assert — no copies: the original is served for every size
        Assertions.assertTrue(variants.isEmpty());
    }

    @Test
    void testAVeryLargeImageStillGetsAnExactMedium() throws IOException {
        // 1. Arrange — large enough to be decoded with subsampling (only every n-th pixel)
        final byte[] original = jpeg(6000, 3000);

        // 2. Act
        final BufferedImage medium = decode(ImageResizer.variantsOf(original).get(ImageSize.MEDIUM).data());

        // 3. Assert — proportions kept: 6000x3000 → 1024x512
        Assertions.assertEquals(1024, medium.getWidth());
        Assertions.assertEquals(512, medium.getHeight());
    }
}
