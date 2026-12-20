package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a reservation message. */
public final class MessageLinksDto extends ResourceLinksDto {

    private String reservation;
    private String sender;
    private String attachment;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static MessageLinksDto ofSelf(final String selfUri) {
        final MessageLinksDto links = new MessageLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code reservation}; a {@code null} URI leaves the relation out. */
    public MessageLinksDto withReservation(final String uri) {
        this.reservation = uri;
        return this;
    }

    @JsonProperty("reservation")
    public String getReservation() {
        return reservation;
    }

    /** Sets {@code sender}; a {@code null} URI leaves the relation out. */
    public MessageLinksDto withSender(final String uri) {
        this.sender = uri;
        return this;
    }

    @JsonProperty("sender")
    public String getSender() {
        return sender;
    }

    /** Sets {@code attachment}; a {@code null} URI leaves the relation out. */
    public MessageLinksDto withAttachment(final String uri) {
        this.attachment = uri;
        return this;
    }

    @JsonProperty("attachment")
    public String getAttachment() {
        return attachment;
    }
}
