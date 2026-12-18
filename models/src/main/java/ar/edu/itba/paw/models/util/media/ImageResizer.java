package ar.edu.itba.paw.models.util.media;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.Map;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ar.edu.itba.paw.models.domain.file.ImageSize;

/**
 * Builds the reduced copies ({@link ImageSize}) of an uploaded image. Decodes the original once, applies the
 * JPEG EXIF orientation (phones store photos sideways plus an orientation tag that browsers honor), and fits the
 * result inside each size's square keeping its proportions. Output is JPEG, or PNG when the image has
 * transparency. Re-encoding also drops the original metadata (for example, GPS position).
 *
 * <p>A size is left out when the image already fits in it, when the JDK's ImageIO cannot decode the format
 * (WebP, AVIF), or when the image is too large to decode safely. Callers then serve the original, so a missing
 * variant is never an error. WebP is left out on purpose: the available Java decoder needs about 25 bytes of
 * heap per pixel (some 350 MB for a 12-megapixel photo) whatever the target size, too much for a shared
 * server, and WebP uploads are already compressed.
 */
public final class ImageResizer {

    private static final Logger LOGGER = LoggerFactory.getLogger(ImageResizer.class);

    /** Decoding guard: a crafted file can declare huge dimensions and exhaust the heap when decoded. */
    static final long MAX_DECODED_PIXELS = 50_000_000L;

    private static final float JPEG_QUALITY = 0.82f;

    private static final int LARGEST_VARIANT = Arrays.stream(ImageSize.values())
            .mapToInt(ImageSize::maxDimension)
            .max()
            .orElseThrow();

    private ImageResizer() {
    }

    /** One encoded reduced copy. */
    public record Resized(byte[] data, String contentType) {
    }

    /**
     * The copies to store for {@code original}, keyed by size. Empty when no size applies (small image,
     * unsupported format, too many pixels or a corrupt file): the original is then served for every size.
     */
    public static Map<ImageSize, Resized> variantsOf(final byte[] original) {
        final Map<ImageSize, Resized> variants = new EnumMap<>(ImageSize.class);
        if (original == null || original.length == 0) {
            return variants;
        }
        try {
            final BufferedImage decoded = decode(original);
            if (decoded == null) {
                return variants;
            }
            BufferedImage source = ExifOrientation.apply(decoded, ExifOrientation.read(original));
            final boolean alpha = source.getColorModel().hasAlpha();
            // Largest size first, so each smaller one is scaled from the previous (faster, same quality).
            final ImageSize[] sizes = ImageSize.values();
            for (int i = sizes.length - 1; i >= 0; i--) {
                final ImageSize size = sizes[i];
                if (Math.max(source.getWidth(), source.getHeight()) <= size.maxDimension()) {
                    continue;
                }
                source = scaleToFit(source, size.maxDimension(), alpha);
                variants.put(size, encode(source, alpha));
            }
            return variants;
        } catch (final IOException | RuntimeException ex) {
            // ImageIO decoders throw unchecked exceptions on corrupt input. A failed variant must not fail the
            // upload: the original is stored and served instead.
            LOGGER.atWarn().setCause(ex).log("Could not build image variants; the original will be served");
            return new EnumMap<>(ImageSize.class);
        }
    }

    private static BufferedImage decode(final byte[] original) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
            if (input == null) {
                return null;
            }
            final Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }
            final ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                final int width = reader.getWidth(0);
                final int height = reader.getHeight(0);
                if ((long) width * height > MAX_DECODED_PIXELS) {
                    return null;
                }
                // Decode straight to a smaller resolution (keeping every n-th pixel): a 20 MiB photo never
                // occupies its full size in the heap, only about twice the largest variant.
                final ImageReadParam param = reader.getDefaultReadParam();
                final int subsampling = Math.max(1, Math.max(width, height) / (2 * LARGEST_VARIANT));
                param.setSourceSubsampling(subsampling, subsampling, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }
    }

    /** Halves the image until it is close to the target, then draws the final size (bilinear at each step). */
    private static BufferedImage scaleToFit(final BufferedImage image, final int maxDimension, final boolean alpha) {
        final double ratio = (double) maxDimension / Math.max(image.getWidth(), image.getHeight());
        final int targetWidth = Math.max(1, (int) Math.round(image.getWidth() * ratio));
        final int targetHeight = Math.max(1, (int) Math.round(image.getHeight() * ratio));
        BufferedImage current = image;
        int width = image.getWidth();
        int height = image.getHeight();
        do {
            width = Math.max(targetWidth, width / 2);
            height = Math.max(targetHeight, height / 2);
            current = draw(current, width, height, alpha);
        } while (width != targetWidth || height != targetHeight);
        return current;
    }

    private static BufferedImage draw(final BufferedImage source, final int width, final int height, final boolean alpha) {
        final BufferedImage target = new BufferedImage(
                width, height, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        final Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static Resized encode(final BufferedImage image, final boolean alpha) throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (alpha) {
            ImageIO.write(image, "png", out);
            return new Resized(out.toByteArray(), "image/png");
        }
        final ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(output);
            final ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return new Resized(out.toByteArray(), "image/jpeg");
    }
}
