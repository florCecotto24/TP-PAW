package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a favorite. */
public final class FavoriteLinksDto extends ResourceLinksDto {

    private String car;
    private String user;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static FavoriteLinksDto ofSelf(final String selfUri) {
        final FavoriteLinksDto links = new FavoriteLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code car}; a {@code null} URI leaves the relation out. */
    public FavoriteLinksDto withCar(final String uri) {
        this.car = uri;
        return this;
    }

    @JsonProperty("car")
    public String getCar() {
        return car;
    }

    /** Sets {@code user}; a {@code null} URI leaves the relation out. */
    public FavoriteLinksDto withUser(final String uri) {
        this.user = uri;
        return this;
    }

    @JsonProperty("user")
    public String getUser() {
        return user;
    }
}
