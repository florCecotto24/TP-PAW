package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of a catalog model. */
public final class ModelLinksDto extends ResourceLinksDto {

    private String brand;
    private String priceInsight;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static ModelLinksDto ofSelf(final String selfUri) {
        final ModelLinksDto links = new ModelLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code brand}; a {@code null} URI leaves the relation out. */
    public ModelLinksDto withBrand(final String uri) {
        this.brand = uri;
        return this;
    }

    @JsonProperty("brand")
    public String getBrand() {
        return brand;
    }

    /** Sets {@code price-insight}; a {@code null} URI leaves the relation out. */
    public ModelLinksDto withPriceInsight(final String uri) {
        this.priceInsight = uri;
        return this;
    }

    @JsonProperty("price-insight")
    public String getPriceInsight() {
        return priceInsight;
    }
}
