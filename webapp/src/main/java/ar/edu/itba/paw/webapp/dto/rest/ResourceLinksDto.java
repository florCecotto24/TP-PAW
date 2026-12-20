package ar.edu.itba.paw.webapp.dto.rest;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Hypermedia {@code links} block ({@code openapi.yaml} {@code Links} schema): each resource has its own subclass
 * with one concrete property per relation, never a generic map (cátedra correction). An absent relation is
 * left out of the JSON.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public abstract class ResourceLinksDto {

    private String self;

    @JsonProperty("self")
    public String getSelf() {
        return self;
    }

    protected void setSelf(final String self) {
        this.self = self;
    }
}
