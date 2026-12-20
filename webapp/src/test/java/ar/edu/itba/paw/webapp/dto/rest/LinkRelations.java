package ar.edu.itba.paw.webapp.dto.rest;

import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The relations a links block announces, read from its JSON as clients see it. */
public final class LinkRelations {

    private static final ObjectMapper JSON = new ObjectMapper();

    private LinkRelations() {
    }

    public static Map<String, String> asJson(final ResourceLinksDto links) {
        return JSON.convertValue(links, new TypeReference<Map<String, String>>() { });
    }

    public static Set<String> of(final ResourceLinksDto links) {
        return asJson(links).keySet();
    }
}
