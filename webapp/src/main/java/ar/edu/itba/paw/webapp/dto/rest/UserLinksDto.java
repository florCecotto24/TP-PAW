package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a user ({@code user.v1}, {@code user.private.v1}, {@code user.contact.v1}); each representation announces only its own. */
public final class UserLinksDto extends ResourceLinksDto {

    private String profilePicture;
    private String cars;
    private String ownedCars;
    private String reservations;
    private String ownedReservations;
    private String favorites;
    private String favoriteCars;
    private String reviews;
    private String identityDocument;
    private String licenseDocument;
    private String blockedOverdueReservation;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static UserLinksDto ofSelf(final String selfUri) {
        final UserLinksDto links = new UserLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code profilePicture}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withProfilePicture(final String uri) {
        this.profilePicture = uri;
        return this;
    }

    @JsonProperty("profilePicture")
    public String getProfilePicture() {
        return profilePicture;
    }

    /** Sets {@code cars}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withCars(final String uri) {
        this.cars = uri;
        return this;
    }

    @JsonProperty("cars")
    public String getCars() {
        return cars;
    }

    /** Sets {@code owned-cars}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withOwnedCars(final String uri) {
        this.ownedCars = uri;
        return this;
    }

    @JsonProperty("owned-cars")
    public String getOwnedCars() {
        return ownedCars;
    }

    /** Sets {@code reservations}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withReservations(final String uri) {
        this.reservations = uri;
        return this;
    }

    @JsonProperty("reservations")
    public String getReservations() {
        return reservations;
    }

    /** Sets {@code owned-reservations}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withOwnedReservations(final String uri) {
        this.ownedReservations = uri;
        return this;
    }

    @JsonProperty("owned-reservations")
    public String getOwnedReservations() {
        return ownedReservations;
    }

    /** Sets {@code favorites}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withFavorites(final String uri) {
        this.favorites = uri;
        return this;
    }

    @JsonProperty("favorites")
    public String getFavorites() {
        return favorites;
    }

    /** Sets {@code favorite-cars}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withFavoriteCars(final String uri) {
        this.favoriteCars = uri;
        return this;
    }

    @JsonProperty("favorite-cars")
    public String getFavoriteCars() {
        return favoriteCars;
    }

    /** Sets {@code reviews}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withReviews(final String uri) {
        this.reviews = uri;
        return this;
    }

    @JsonProperty("reviews")
    public String getReviews() {
        return reviews;
    }

    /** Sets {@code identityDocument}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withIdentityDocument(final String uri) {
        this.identityDocument = uri;
        return this;
    }

    @JsonProperty("identityDocument")
    public String getIdentityDocument() {
        return identityDocument;
    }

    /** Sets {@code licenseDocument}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withLicenseDocument(final String uri) {
        this.licenseDocument = uri;
        return this;
    }

    @JsonProperty("licenseDocument")
    public String getLicenseDocument() {
        return licenseDocument;
    }

    /** Sets {@code blocked-overdue-reservation}; a {@code null} URI leaves the relation out. */
    public UserLinksDto withBlockedOverdueReservation(final String uri) {
        this.blockedOverdueReservation = uri;
        return this;
    }

    @JsonProperty("blocked-overdue-reservation")
    public String getBlockedOverdueReservation() {
        return blockedOverdueReservation;
    }
}
