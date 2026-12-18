package ar.edu.itba.paw.models.util.media;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * The EXIF orientation tag of a JPEG (TIFF tag {@code 0x0112}, values 1 to 8). Phones save photos as the
 * sensor sees them and record how to rotate them; browsers apply it, ImageIO does not. Without it, a
 * thumbnail of a portrait photo would come out sideways next to an upright original.
 */
final class ExifOrientation {

    /** No transformation needed. */
    static final int NORMAL = 1;

    private static final int ORIENTATION_TAG = 0x0112;

    private ExifOrientation() {
    }

    /** The orientation stored in {@code data}, or {@link #NORMAL} when it is not a JPEG or has no valid tag. */
    static int read(final byte[] data) {
        if (data == null || data.length < 4 || u8(data, 0) != 0xFF || u8(data, 1) != 0xD8) {
            return NORMAL;
        }
        int pos = 2;
        while (pos + 4 <= data.length && u8(data, pos) == 0xFF) {
            final int marker = u8(data, pos + 1);
            if (marker == 0xDA || marker == 0xD9) {
                return NORMAL; // image data (SOS) or end (EOI): no EXIF before it
            }
            final int segmentLength = u16(data, pos + 2, false);
            final int segmentEnd = pos + 2 + segmentLength;
            if (segmentLength < 2 || segmentEnd > data.length) {
                return NORMAL;
            }
            if (marker == 0xE1 && isExifHeader(data, pos + 4, segmentEnd)) {
                return readTiffOrientation(data, pos + 10, segmentEnd);
            }
            pos = segmentEnd;
        }
        return NORMAL;
    }

    /** {@code image} as it should be displayed for {@code orientation}. */
    static BufferedImage apply(final BufferedImage image, final int orientation) {
        return switch (orientation) {
            case 2 -> flipHorizontal(image);
            case 3 -> rotateClockwise(rotateClockwise(image));
            case 4 -> flipVertical(image);
            case 5 -> flipHorizontal(rotateClockwise(image)); // transpose
            case 6 -> rotateClockwise(image);
            case 7 -> flipVertical(rotateClockwise(image)); // transverse
            case 8 -> rotateClockwise(rotateClockwise(rotateClockwise(image)));
            default -> image;
        };
    }

    private static boolean isExifHeader(final byte[] data, final int start, final int end) {
        return start + 6 <= end
                && data[start] == 'E' && data[start + 1] == 'x' && data[start + 2] == 'i' && data[start + 3] == 'f'
                && data[start + 4] == 0 && data[start + 5] == 0;
    }

    private static int readTiffOrientation(final byte[] data, final int tiff, final int end) {
        if (tiff + 8 > end) {
            return NORMAL;
        }
        final boolean littleEndian;
        if (data[tiff] == 'I' && data[tiff + 1] == 'I') {
            littleEndian = true;
        } else if (data[tiff] == 'M' && data[tiff + 1] == 'M') {
            littleEndian = false;
        } else {
            return NORMAL;
        }
        if (u16(data, tiff + 2, littleEndian) != 42) {
            return NORMAL;
        }
        final long ifdOffset = u32(data, tiff + 4, littleEndian);
        if (ifdOffset < 8 || tiff + ifdOffset + 2 > end) {
            return NORMAL;
        }
        final int ifd = tiff + (int) ifdOffset;
        final int entries = u16(data, ifd, littleEndian);
        for (int i = 0; i < entries; i++) {
            final int entry = ifd + 2 + i * 12;
            if (entry + 12 > end) {
                return NORMAL;
            }
            if (u16(data, entry, littleEndian) == ORIENTATION_TAG) {
                final int value = u16(data, entry + 8, littleEndian);
                return value >= 1 && value <= 8 ? value : NORMAL;
            }
        }
        return NORMAL;
    }

    private static BufferedImage rotateClockwise(final BufferedImage image) {
        final BufferedImage target = blank(image, image.getHeight(), image.getWidth());
        final Graphics2D graphics = target.createGraphics();
        try {
            graphics.translate(image.getHeight(), 0);
            graphics.rotate(Math.PI / 2);
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static BufferedImage flipHorizontal(final BufferedImage image) {
        final int w = image.getWidth();
        final int h = image.getHeight();
        final BufferedImage target = blank(image, w, h);
        final Graphics2D graphics = target.createGraphics();
        try {
            graphics.drawImage(image, w, 0, 0, h, 0, 0, w, h, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static BufferedImage flipVertical(final BufferedImage image) {
        final int w = image.getWidth();
        final int h = image.getHeight();
        final BufferedImage target = blank(image, w, h);
        final Graphics2D graphics = target.createGraphics();
        try {
            graphics.drawImage(image, 0, h, w, 0, 0, 0, w, h, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static BufferedImage blank(final BufferedImage like, final int width, final int height) {
        return new BufferedImage(width, height,
                like.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
    }

    private static int u8(final byte[] data, final int index) {
        return data[index] & 0xFF;
    }

    private static int u16(final byte[] data, final int index, final boolean littleEndian) {
        return littleEndian
                ? u8(data, index) | (u8(data, index + 1) << 8)
                : (u8(data, index) << 8) | u8(data, index + 1);
    }

    private static long u32(final byte[] data, final int index, final boolean littleEndian) {
        return littleEndian
                ? (long) u16(data, index, true) | ((long) u16(data, index + 2, true) << 16)
                : ((long) u16(data, index, false) << 16) | u16(data, index + 2, false);
    }
}
