package ar.edu.itba.paw.models.util.media;

import java.util.Set;

/**
 * Allowed MIME types for reservation chat attachments. The file name only counts when the browser does not know the
 * type and sends none or a generic {@code application/octet-stream}; any other declared type must be on the list.
 */
public final class ChatAttachmentContentTypes {

    // Explicit raster allowlist: scriptable image/svg+xml is rejected (inline stored-XSS vector).
    private static final Set<String> IMAGES =
            Set.of("image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp");
    private static final Set<String> DOCUMENTS = Set.of(
            ContentTypes.PDF,
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-powerpoint",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "text/plain",
            "application/zip",
            "application/x-zip-compressed");
    private static final Set<String> EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "gif", "webp", "bmp",
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "zip");

    private ChatAttachmentContentTypes() {
    }

    public static boolean isAllowed(final String contentType, final String fileName) {
        if (ContentTypes.isUnknown(contentType)) {
            return EXTENSIONS.contains(ContentTypes.extension(fileName)) || ContentTypes.hasVideoExtension(fileName);
        }
        final String type = ContentTypes.bare(contentType);
        return IMAGES.contains(type) || DOCUMENTS.contains(type) || ContentTypes.isAllowedVideo(type);
    }
}
