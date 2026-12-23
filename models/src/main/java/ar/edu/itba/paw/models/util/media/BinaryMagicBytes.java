package ar.edu.itba.paw.models.util.media;

import java.util.Optional;

/**
 * Magic-byte sniffing for document uploads (KYC, receipts, insurance). Declared {@code Content-Type}
 * alone is not trusted: clients can spoof MIME while sending SVG or other markup.
 */
public final class BinaryMagicBytes {

    private BinaryMagicBytes() {
    }

    /**
     * The canonical MIME of the leading bytes when they are a known raster image or a PDF.
     */
    public static Optional<String> sniffMime(final byte[] data) {
        if (data == null || data.length < 2) {
            return Optional.empty();
        }
        if (data.length >= 4
                && data[0] == 0x25
                && data[1] == 0x50
                && data[2] == 0x44
                && data[3] == 0x46) {
            return Optional.of(ContentTypes.PDF);
        }
        if (data[0] == (byte) 0xff && data[1] == (byte) 0xd8) {
            return Optional.of("image/jpeg");
        }
        if (data.length >= 4
                && data[0] == (byte) 0x89
                && data[1] == 0x50
                && data[2] == 0x4e
                && data[3] == 0x47) {
            return Optional.of("image/png");
        }
        if (data.length >= 3
                && data[0] == 0x47
                && data[1] == 0x49
                && data[2] == 0x46) {
            return Optional.of("image/gif");
        }
        if (data.length >= 12
                && data[0] == 0x52
                && data[1] == 0x49
                && data[2] == 0x46
                && data[3] == 0x46
                && data[8] == 0x57
                && data[9] == 0x45
                && data[10] == 0x42
                && data[11] == 0x50) {
            return Optional.of("image/webp");
        }
        return Optional.empty();
    }

    /**
     * {@code video/mp4}, {@code video/quicktime} or {@code video/webm} when the leading bytes are an ISO base media
     * {@code ftyp} box or an EBML header.
     */
    public static Optional<String> sniffVideoMime(final byte[] data) {
        if (data == null || data.length < 4) {
            return Optional.empty();
        }
        if (data[0] == 0x1a && data[1] == 0x45 && data[2] == (byte) 0xdf && data[3] == (byte) 0xa3) {
            return Optional.of("video/webm");
        }
        if (data.length >= 12 && data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p') {
            final boolean quickTime = data[8] == 'q' && data[9] == 't' && data[10] == ' ' && data[11] == ' ';
            return Optional.of(quickTime ? "video/quicktime" : "video/mp4");
        }
        return Optional.empty();
    }

    /**
     * True when {@code declaredContentType} is on the document allowlist and the payload magic bytes
     * match that type.
     */
    public static boolean matchesDeclared(final String declaredContentType, final byte[] data) {
        return sniffMime(data).filter(ContentTypes.bare(declaredContentType)::equals).isPresent();
    }
}
