package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of the API index ({@code GET /}): itself, the client configuration and every top-level collection. */
public final class ApiIndexLinksDto extends ResourceLinksDto {

    private String config;
    private String users;
    private String cars;
    private String reservations;
    private String reviews;
    private String brands;
    private String models;
    private String neighborhoods;

    /** Builds the links from the index URI and one href per relation. */
    public static ApiIndexLinksDto of(
            final String self,
            final String config,
            final String users,
            final String cars,
            final String reservations,
            final String reviews,
            final String brands,
            final String models,
            final String neighborhoods) {
        final ApiIndexLinksDto links = new ApiIndexLinksDto();
        links.setSelf(self);
        links.config = config;
        links.users = users;
        links.cars = cars;
        links.reservations = reservations;
        links.reviews = reviews;
        links.brands = brands;
        links.models = models;
        links.neighborhoods = neighborhoods;
        return links;
    }

    @JsonProperty("config")
    public String getConfig() {
        return config;
    }

    @JsonProperty("users")
    public String getUsers() {
        return users;
    }

    @JsonProperty("cars")
    public String getCars() {
        return cars;
    }

    @JsonProperty("reservations")
    public String getReservations() {
        return reservations;
    }

    @JsonProperty("reviews")
    public String getReviews() {
        return reviews;
    }

    @JsonProperty("brands")
    public String getBrands() {
        return brands;
    }

    @JsonProperty("models")
    public String getModels() {
        return models;
    }

    @JsonProperty("neighborhoods")
    public String getNeighborhoods() {
        return neighborhoods;
    }
}
