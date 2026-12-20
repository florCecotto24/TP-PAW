package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of an availability period, or of a month stretch or bookable segment (no {@code self}: they point to the period they come from). */
public final class AvailabilityLinksDto extends ResourceLinksDto {

    private String availability;
    private String car;
    private String neighborhood;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static AvailabilityLinksDto ofSelf(final String selfUri) {
        final AvailabilityLinksDto links = new AvailabilityLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code availability}; a {@code null} URI leaves the relation out. */
    public AvailabilityLinksDto withAvailability(final String uri) {
        this.availability = uri;
        return this;
    }

    @JsonProperty("availability")
    public String getAvailability() {
        return availability;
    }

    /** Sets {@code car}; a {@code null} URI leaves the relation out. */
    public AvailabilityLinksDto withCar(final String uri) {
        this.car = uri;
        return this;
    }

    @JsonProperty("car")
    public String getCar() {
        return car;
    }

    /** Sets {@code neighborhood}; a {@code null} URI leaves the relation out. */
    public AvailabilityLinksDto withNeighborhood(final String uri) {
        this.neighborhood = uri;
        return this;
    }

    @JsonProperty("neighborhood")
    public String getNeighborhood() {
        return neighborhood;
    }
}
