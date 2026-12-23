package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a car ({@code car.v1}, {@code car.summary.v1}, {@code car.private.v1}). */
public final class CarLinksDto extends ResourceLinksDto {

    private String owner;
    private String model;
    private String brand;
    private String priceInsight;
    private String pictures;
    private String availabilities;
    private String bookableSegments;
    private String insurance;
    private String earnings;
    private String reservations;
    private String reviews;
    private String similar;
    private String cover;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static CarLinksDto ofSelf(final String selfUri) {
        final CarLinksDto links = new CarLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code owner}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withOwner(final String uri) {
        this.owner = uri;
        return this;
    }

    @JsonProperty("owner")
    public String getOwner() {
        return owner;
    }

    /** Sets {@code model}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withModel(final String uri) {
        this.model = uri;
        return this;
    }

    @JsonProperty("model")
    public String getModel() {
        return model;
    }

    /** Sets {@code brand}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withBrand(final String uri) {
        this.brand = uri;
        return this;
    }

    @JsonProperty("brand")
    public String getBrand() {
        return brand;
    }

    /** Sets {@code price-insight}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withPriceInsight(final String uri) {
        this.priceInsight = uri;
        return this;
    }

    @JsonProperty("price-insight")
    public String getPriceInsight() {
        return priceInsight;
    }

    /** Sets {@code pictures}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withPictures(final String uri) {
        this.pictures = uri;
        return this;
    }

    @JsonProperty("pictures")
    public String getPictures() {
        return pictures;
    }

    /** Sets {@code availabilities}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withAvailabilities(final String uri) {
        this.availabilities = uri;
        return this;
    }

    @JsonProperty("availabilities")
    public String getAvailabilities() {
        return availabilities;
    }

    /** Sets {@code bookable-segments}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withBookableSegments(final String uri) {
        this.bookableSegments = uri;
        return this;
    }

    @JsonProperty("bookable-segments")
    public String getBookableSegments() {
        return bookableSegments;
    }

    /** Sets {@code insurance}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withInsurance(final String uri) {
        this.insurance = uri;
        return this;
    }

    @JsonProperty("insurance")
    public String getInsurance() {
        return insurance;
    }

    /** Sets {@code earnings}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withEarnings(final String uri) {
        this.earnings = uri;
        return this;
    }

    @JsonProperty("earnings")
    public String getEarnings() {
        return earnings;
    }

    /** Sets {@code reservations}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withReservations(final String uri) {
        this.reservations = uri;
        return this;
    }

    @JsonProperty("reservations")
    public String getReservations() {
        return reservations;
    }

    /** Sets {@code reviews}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withReviews(final String uri) {
        this.reviews = uri;
        return this;
    }

    @JsonProperty("reviews")
    public String getReviews() {
        return reviews;
    }

    /** Sets {@code similar}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withSimilar(final String uri) {
        this.similar = uri;
        return this;
    }

    @JsonProperty("similar")
    public String getSimilar() {
        return similar;
    }

    /** Sets {@code cover}; a {@code null} URI leaves the relation out. */
    public CarLinksDto withCover(final String uri) {
        this.cover = uri;
        return this;
    }

    @JsonProperty("cover")
    public String getCover() {
        return cover;
    }
}
