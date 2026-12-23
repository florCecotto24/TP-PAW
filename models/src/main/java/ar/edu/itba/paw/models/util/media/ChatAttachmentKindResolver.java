package ar.edu.itba.paw.models.util.media;

/** Maps stored file metadata to a chat UI display category. */
public final class ChatAttachmentKindResolver {

    private ChatAttachmentKindResolver() {
    }

    /** The category of the declared type, or the one of the file name when the type has none. */
    public static ChatAttachmentKind resolve(final String contentType, final String fileName) {
        final ChatAttachmentKind declared = kindOfType(ContentTypes.bare(contentType));
        return declared == ChatAttachmentKind.GENERIC ? kindOfExtension(ContentTypes.extension(fileName)) : declared;
    }

    private static ChatAttachmentKind kindOfType(final String type) {
        if (type.startsWith("image/")) {
            return ChatAttachmentKind.IMAGE;
        }
        if (type.startsWith("video/")) {
            return ChatAttachmentKind.VIDEO;
        }
        return switch (type) {
            case ContentTypes.PDF -> ChatAttachmentKind.PDF;
            case "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ->
                    ChatAttachmentKind.DOCUMENT;
            default -> ChatAttachmentKind.GENERIC;
        };
    }

    private static ChatAttachmentKind kindOfExtension(final String extension) {
        return switch (extension) {
            case "jpg", "jpeg", "png", "gif", "webp", "bmp" -> ChatAttachmentKind.IMAGE;
            case "mp4", "webm", "mov" -> ChatAttachmentKind.VIDEO;
            case "pdf" -> ChatAttachmentKind.PDF;
            case "doc", "docx" -> ChatAttachmentKind.DOCUMENT;
            default -> ChatAttachmentKind.GENERIC;
        };
    }
}
