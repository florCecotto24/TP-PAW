package ar.edu.itba.paw.models.util.media;

import java.util.Locale;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.file.Image;

/** Allowed MIME types for car gallery uploads (photos and short videos). */
public final class CarGalleryMediaContentTypes {

    private static final String GENERIC_BINARY = "application/octet-stream";

    private CarGalleryMediaContentTypes() {
    }

    public static boolean isImageContentType(final String contentType) {
        return Image.isImageContentType(contentType);
    }

    /**
     * Whether a multipart part announces itself as a video, which only picks the size limit that applies to
     * it. A browser that does not know the type of a {@code .mov} sends {@code application/octet-stream}, so
     * the file name counts in that case. Whether the bytes are a video is decided by
     * {@link #detectVideoContentType}.
     */
    public static boolean isDeclaredVideo(final String contentType, final String fileName) {
        final String declared = normalize(contentType);
        if (declared == null || GENERIC_BINARY.equals(declared)) {
            return hasVideoExtension(fileName);
        }
        return isAllowedVideoType(declared);
    }

    /**
     * The video type read from the bytes, empty when the upload is not an allowed video. The declared type must be
     * an allowed video type or a generic one; the stored type is always the detected one, never what the client
     * declared.
     */
    public static Optional<String> detectVideoContentType(final String contentType, final byte[] data) {
        final String declared = normalize(contentType);
        if (declared != null && !GENERIC_BINARY.equals(declared) && !isAllowedVideoType(declared)) {
            return Optional.empty();
        }
        return BinaryMagicBytes.sniffVideoMime(data);
    }

    /** Whether a stored type can be served inline from the gallery. */
    public static boolean isServableInline(final String contentType) {
        final String type = normalize(contentType);
        return type != null && (isImageContentType(type) || isAllowedVideoType(type));
    }

    private static boolean isAllowedVideoType(final String contentType) {
        return "video/mp4".equals(contentType)
                || "video/webm".equals(contentType)
                || "video/quicktime".equals(contentType);
    }

    private static boolean hasVideoExtension(final String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        final String lower = fileName.trim().toLowerCase(Locale.ROOT);
        final int dot = lower.lastIndexOf('.');
        if (dot < 0 || dot == lower.length() - 1) {
            return false;
        }
        return switch (lower.substring(dot + 1)) {
            case "mp4", "webm", "mov" -> true;
            default -> false;
        };
    }

    private static String normalize(final String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return null;
        }
        final String t = contentType.trim().toLowerCase(Locale.ROOT);
        final int semi = t.indexOf(';');
        return semi < 0 ? t : t.substring(0, semi).trim();
    }
}
