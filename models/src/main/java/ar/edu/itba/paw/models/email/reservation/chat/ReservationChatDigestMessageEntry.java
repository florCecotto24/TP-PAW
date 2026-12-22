package ar.edu.itba.paw.models.email.reservation.chat;

import java.util.Objects;

/** One chat message line inside an hourly digest email; a message with only a file has an empty preview. */
public final class ReservationChatDigestMessageEntry {

    private final String senderFullName;
    private final String messagePreview;
    private final String sentAt;
    private final boolean attachmentOnly;

    public ReservationChatDigestMessageEntry(
            final String senderFullName,
            final String messagePreview,
            final String sentAt,
            final boolean attachmentOnly) {
        this.senderFullName = Objects.requireNonNull(senderFullName, "senderFullName");
        this.messagePreview = Objects.requireNonNull(messagePreview, "messagePreview");
        this.sentAt = Objects.requireNonNull(sentAt, "sentAt");
        this.attachmentOnly = attachmentOnly;
    }

    public String getSenderFullName() {
        return senderFullName;
    }

    public String getMessagePreview() {
        return messagePreview;
    }

    public String getSentAt() {
        return sentAt;
    }

    public boolean isAttachmentOnly() {
        return attachmentOnly;
    }
}
