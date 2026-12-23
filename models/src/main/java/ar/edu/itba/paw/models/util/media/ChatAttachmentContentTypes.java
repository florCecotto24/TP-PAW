package ar.edu.itba.paw.models.util.media;

import java.util.Set;

/**
 * Allowed MIME types for reservation chat attachments. The file name decides when the browser does not know the type
 * and sends none or a generic {@code application/octet-stream}; any other declared type must be on the list, and the
 * name must not carry an extension that is not allowed.
 */
public final class ChatAttachmentContentTypes {

    // Explicit raster allowlist: scriptable image/svg+xml is rejected (inline stored-XSS vector).
    private static final Set<String> IMAGES =
            Set.of("image/jpeg", "image/png", "image/gif", "image/webp");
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
            "jpg", "jpeg", "png", "gif", "webp",
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "zip");
    /** Names a browser gives an allowed type without being on the list above. */
    private static final Set<String> TYPED_EXTENSIONS = Set.of("csv", "log", "jfif", "jpe", "pjpeg", "pjp", "m4v");

    private ChatAttachmentContentTypes() {
    }

    public static boolean isAllowed(final String contentType, final String fileName) {
        if (ContentTypes.isUnknown(contentType)) {
            return hasListedExtension(fileName);
        }
        final String type = ContentTypes.bare(contentType);
        if (!IMAGES.contains(type) && !DOCUMENTS.contains(type) && !ContentTypes.isAllowedVideo(type)) {
            return false;
        }
        // The other party downloads the file under this name, whatever type was declared.
        final String name = withoutTrailingDots(fileName);
        final String extension = ContentTypes.extension(name);
        return extension.isEmpty() || TYPED_EXTENSIONS.contains(extension) || hasListedExtension(name);
    }

    private static boolean hasListedExtension(final String fileName) {
        return EXTENSIONS.contains(ContentTypes.extension(fileName)) || ContentTypes.hasVideoExtension(fileName);
    }

    /** Windows drops the dots and spaces that end a name, so the extension is the one before them. */
    private static String withoutTrailingDots(final String fileName) {
        if (fileName == null) {
            return null;
        }
        int end = fileName.length();
        while (end > 0 && (fileName.charAt(end - 1) == '.' || Character.isWhitespace(fileName.charAt(end - 1)))) {
            end--;
        }
        return fileName.substring(0, end);
    }
}
