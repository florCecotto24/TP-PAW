package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a review. */
public final class ReviewLinksDto extends ResourceLinksDto {

    private String author;
    private String car;
    private String image;
    private String recipient;
    private String reservation;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static ReviewLinksDto ofSelf(final String selfUri) {
        final ReviewLinksDto links = new ReviewLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code author}; a {@code null} URI leaves the relation out. */
    public ReviewLinksDto withAuthor(final String uri) {
        this.author = uri;
        return this;
    }

    @JsonProperty("author")
    public String getAuthor() {
        return author;
    }

    /** Sets {@code car}; a {@code null} URI leaves the relation out. */
    public ReviewLinksDto withCar(final String uri) {
        this.car = uri;
        return this;
    }

    @JsonProperty("car")
    public String getCar() {
        return car;
    }

    /** Sets {@code image}; a {@code null} URI leaves the relation out. */
    public ReviewLinksDto withImage(final String uri) {
        this.image = uri;
        return this;
    }

    @JsonProperty("image")
    public String getImage() {
        return image;
    }

    /** Sets {@code recipient}; a {@code null} URI leaves the relation out. */
    public ReviewLinksDto withRecipient(final String uri) {
        this.recipient = uri;
        return this;
    }

    @JsonProperty("recipient")
    public String getRecipient() {
        return recipient;
    }

    /** Sets {@code reservation}; a {@code null} URI leaves the relation out. */
    public ReviewLinksDto withReservation(final String uri) {
        this.reservation = uri;
        return this;
    }

    @JsonProperty("reservation")
    public String getReservation() {
        return reservation;
    }
}
