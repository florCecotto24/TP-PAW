package ar.edu.itba.paw.webapp.api.common;

/**
 * The media types of the binary resources, as constants for {@code @Consumes} and {@code @Produces}: a binary
 * {@code PUT} that names the types it stores answers 415 to any other, and a binary {@code GET} that names the
 * types it serves answers 406 to a client that accepts none of them.
 */
public final class BinaryMediaTypes {

    public static final String IMAGE_JPEG = "image/jpeg";
    public static final String IMAGE_PNG = "image/png";
    public static final String IMAGE_GIF = "image/gif";
    public static final String IMAGE_WEBP = "image/webp";
    public static final String IMAGE_ANY = "image/*";
    public static final String VIDEO_MP4 = "video/mp4";
    public static final String VIDEO_WEBM = "video/webm";
    public static final String VIDEO_QUICKTIME = "video/quicktime";
    public static final String VIDEO_ANY = "video/*";
    public static final String APPLICATION_PDF = "application/pdf";
    public static final String APPLICATION_ZIP = "application/zip";
    public static final String APPLICATION_X_ZIP = "application/x-zip-compressed";
    public static final String MS_WORD = "application/msword";
    public static final String MS_WORD_OPENXML =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    public static final String MS_EXCEL = "application/vnd.ms-excel";
    public static final String MS_EXCEL_OPENXML = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    public static final String MS_POWERPOINT = "application/vnd.ms-powerpoint";
    public static final String MS_POWERPOINT_OPENXML =
            "application/vnd.openxmlformats-officedocument.presentationml.presentation";

    private BinaryMediaTypes() {
    }
}
