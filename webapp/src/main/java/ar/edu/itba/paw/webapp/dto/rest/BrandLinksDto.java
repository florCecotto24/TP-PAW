package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a catalog brand. */
public final class BrandLinksDto extends ResourceLinksDto {

    private String models;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static BrandLinksDto ofSelf(final String selfUri) {
        final BrandLinksDto links = new BrandLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code models}; a {@code null} URI leaves the relation out. */
    public BrandLinksDto withModels(final String uri) {
        this.models = uri;
        return this;
    }

    @JsonProperty("models")
    public String getModels() {
        return models;
    }
}
