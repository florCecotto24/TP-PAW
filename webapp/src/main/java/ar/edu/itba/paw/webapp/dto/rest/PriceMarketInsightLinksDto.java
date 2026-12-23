package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Links of the day-price statistics of a model. */
public final class PriceMarketInsightLinksDto extends ResourceLinksDto {

    private String model;

    /** Links with only {@code self}; add the related resources with the {@code with*} methods. */
    public static PriceMarketInsightLinksDto ofSelf(final String selfUri) {
        final PriceMarketInsightLinksDto links = new PriceMarketInsightLinksDto();
        links.setSelf(selfUri);
        return links;
    }

    /** Sets {@code model}; a {@code null} URI leaves the relation out. */
    public PriceMarketInsightLinksDto withModel(final String uri) {
        this.model = uri;
        return this;
    }

    @JsonProperty("model")
    public String getModel() {
        return model;
    }
}
