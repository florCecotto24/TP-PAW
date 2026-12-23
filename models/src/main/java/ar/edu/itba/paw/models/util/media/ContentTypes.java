package ar.edu.itba.paw.models.util.media;

import java.util.Locale;
import java.util.Set;

/** The parts of an upload's {@code Content-Type} and file name that every upload rule reads. */
public final class ContentTypes {

    /** What a browser sends when it does not know the type of a file. */
    public static final String GENERIC_BINARY = "application/octet-stream";
    public static final String PDF = "application/pdf";

    private static final Set<String> VIDEOS = Set.of("video/mp4", "video/webm", "video/quicktime");
    private static final Set<String> VIDEO_EXTENSIONS = Set.of("mp4", "webm", "mov");

    private ContentTypes() {
    }

    /** The type in lower case and without parameters ({@code image/png; charset=x} is {@code image/png}). */
    public static String bare(final String contentType) {
        if (contentType == null) {
            return "";
        }
        final int parameters = contentType.indexOf(';');
        return (parameters < 0 ? contentType : contentType.substring(0, parameters)).trim().toLowerCase(Locale.ROOT);
    }

    /** The type as declared, or the generic one when there is none. */
    public static String orGeneric(final String contentType) {
        return contentType == null || contentType.isBlank() ? GENERIC_BINARY : contentType;
    }

    /** Whether the declared type says nothing about the file, so its name has to decide. */
    public static boolean isUnknown(final String contentType) {
        final String type = bare(contentType);
        return type.isEmpty() || GENERIC_BINARY.equals(type);
    }

    public static boolean isAllowedVideo(final String contentType) {
        return VIDEOS.contains(bare(contentType));
    }

    public static boolean hasVideoExtension(final String fileName) {
        return VIDEO_EXTENSIONS.contains(extension(fileName));
    }

    /** The extension in lower case and without the dot, empty when the name has none. */
    public static String extension(final String fileName) {
        if (fileName == null) {
            return "";
        }
        final String name = fileName.trim();
        final int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
