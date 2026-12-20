package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a car gallery picture. */
public final class PictureLinksDto extends ResourceLinksDto {

    private String car;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static PictureLinksDto ofSelf(final String selfUri) {
        final PictureLinksDto links = new PictureLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code car}; a {@code null} URI leaves the relation out. */
    public PictureLinksDto withCar(final String uri) {
        this.car = uri;
        return this;
    }

    @JsonProperty("car")
    public String getCar() {
        return car;
    }
}
