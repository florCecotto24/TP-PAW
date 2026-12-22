package ar.edu.itba.paw.models.util.media;

import java.util.Optional;

import ar.edu.itba.paw.models.domain.file.Image;

/** Allowed MIME types for car gallery uploads (photos and short videos). */
public final class CarGalleryMediaContentTypes {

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
        return ContentTypes.isUnknown(contentType)
                ? ContentTypes.hasVideoExtension(fileName)
                : ContentTypes.isAllowedVideo(contentType);
    }

    /**
     * The video type read from the bytes, empty when the upload is not an allowed video. The declared type must be
     * an allowed video type or a generic one; the stored type is always the detected one, never what the client
     * declared.
     */
    public static Optional<String> detectVideoContentType(final String contentType, final byte[] data) {
        if (!ContentTypes.isUnknown(contentType) && !ContentTypes.isAllowedVideo(contentType)) {
            return Optional.empty();
        }
        return BinaryMagicBytes.sniffVideoMime(data);
    }

    /** Whether a stored type can be served inline from the gallery. */
    public static boolean isServableInline(final String contentType) {
        return isImageContentType(ContentTypes.bare(contentType)) || ContentTypes.isAllowedVideo(contentType);
    }
}
