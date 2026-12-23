package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a neighborhood. */
public final class NeighborhoodLinksDto extends ResourceLinksDto {

    private String cars;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static NeighborhoodLinksDto ofSelf(final String selfUri) {
        final NeighborhoodLinksDto links = new NeighborhoodLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code cars}; a {@code null} URI leaves the relation out. */
    public NeighborhoodLinksDto withCars(final String uri) {
        this.cars = uri;
        return this;
    }

    @JsonProperty("cars")
    public String getCars() {
        return cars;
    }
}
