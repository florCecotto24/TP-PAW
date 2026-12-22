package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a reservation ({@code reservation.v1}, {@code reservation.summary.v1}). */
public final class ReservationLinksDto extends ResourceLinksDto {

    private String car;
    private String availability;
    private String rider;
    private String owner;
    private String messages;
    private String reviews;
    private String paymentReceipt;
    private String refundReceipt;
    private String cover;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static ReservationLinksDto ofSelf(final String selfUri) {
        final ReservationLinksDto links = new ReservationLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code car}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withCar(final String uri) {
        this.car = uri;
        return this;
    }

    @JsonProperty("car")
    public String getCar() {
        return car;
    }

    /** Sets {@code availability}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withAvailability(final String uri) {
        this.availability = uri;
        return this;
    }

    @JsonProperty("availability")
    public String getAvailability() {
        return availability;
    }

    /** Sets {@code rider}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withRider(final String uri) {
        this.rider = uri;
        return this;
    }

    @JsonProperty("rider")
    public String getRider() {
        return rider;
    }

    /** Sets {@code owner}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withOwner(final String uri) {
        this.owner = uri;
        return this;
    }

    @JsonProperty("owner")
    public String getOwner() {
        return owner;
    }

    /** Sets {@code messages}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withMessages(final String uri) {
        this.messages = uri;
        return this;
    }

    @JsonProperty("messages")
    public String getMessages() {
        return messages;
    }

    /** Sets {@code reviews}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withReviews(final String uri) {
        this.reviews = uri;
        return this;
    }

    @JsonProperty("reviews")
    public String getReviews() {
        return reviews;
    }

    /** Sets {@code payment-receipt}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withPaymentReceipt(final String uri) {
        this.paymentReceipt = uri;
        return this;
    }

    @JsonProperty("payment-receipt")
    public String getPaymentReceipt() {
        return paymentReceipt;
    }

    /** Sets {@code refund-receipt}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withRefundReceipt(final String uri) {
        this.refundReceipt = uri;
        return this;
    }

    @JsonProperty("refund-receipt")
    public String getRefundReceipt() {
        return refundReceipt;
    }

    /** Sets {@code cover}; a {@code null} URI leaves the relation out. */
    public ReservationLinksDto withCover(final String uri) {
        this.cover = uri;
        return this;
    }

    @JsonProperty("cover")
    public String getCover() {
        return cover;
    }
}
