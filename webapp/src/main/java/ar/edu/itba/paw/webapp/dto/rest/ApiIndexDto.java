package ar.edu.itba.paw.webapp.dto.rest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.ws.rs.core.UriInfo;

/**
 * HATEOAS API entry point ({@code GET /api/}). Exposes typed {@code links} for navigation and a
 * {@code resources} map ({@code href}, supported collection {@code queryParams} and the canonical
 * item URI template of each collection).
 */
public final class ApiIndexDto {

    private ApiIndexLinksDto links;
    private Map<String, ResourceDescriptor> resources = new LinkedHashMap<>();

    public ApiIndexDto() {
    }

    public static ApiIndexDto from(final UriInfo uriInfo) {
        final ApiIndexDto dto = new ApiIndexDto();
        final var base = uriInfo.getBaseUriBuilder();

        dto.links = ApiIndexLinksDto.of(
                base.build().toString(),
                href(uriInfo, "config"),
                href(uriInfo, "users"),
                href(uriInfo, "cars"),
                href(uriInfo, "reservations"),
                href(uriInfo, "reviews"),
                href(uriInfo, "brands"),
                href(uriInfo, "models"),
                href(uriInfo, "neighborhoods"));

        dto.resources.put("users", ResourceDescriptor.of(href(uriInfo, "users"), itemTemplate(uriInfo, "users"),
                List.of("page", "pageSize", "blocked", "role", "q", "email")));
        dto.resources.put("cars", ResourceDescriptor.of(href(uriInfo, "cars"), itemTemplate(uriInfo, "cars"),
                List.of("page", "pageSize", "q", "owner", "similarTo", "favoriteOf", "category", "transmission",
                        "powertrain", "priceMin", "priceMax", "priceMarket", "rating", "neighborhood", "from",
                        "until", "flexible", "flexMonth", "flexDays", "status", "sort")));
        dto.resources.put("reservations", ResourceDescriptor.of(
                href(uriInfo, "reservations"), itemTemplate(uriInfo, "reservations"),
                List.of("page", "pageSize", "rider", "owner", "car", "status", "q",
                        "category", "transmission", "powertrain", "priceMin", "priceMax", "rating", "sort")));
        dto.resources.put("reviews", ResourceDescriptor.of(href(uriInfo, "reviews"), itemTemplate(uriInfo, "reviews"),
                List.of("car", "recipient", "reservation", "page", "pageSize")));
        dto.resources.put("brands", ResourceDescriptor.of(href(uriInfo, "brands"), itemTemplate(uriInfo, "brands"),
                List.of("validated", "page", "pageSize")));
        dto.resources.put("models", ResourceDescriptor.of(href(uriInfo, "models"), itemTemplate(uriInfo, "models"),
                List.of("brand", "validated", "page", "pageSize")));
        dto.resources.put("neighborhoods", ResourceDescriptor.of(href(uriInfo, "neighborhoods"),
                itemTemplate(uriInfo, "neighborhoods"), List.of("page", "pageSize")));

        return dto;
    }

    private static String href(final UriInfo uriInfo, final String collection) {
        return uriInfo.getBaseUriBuilder().path(collection).build().toString();
    }

    private static String itemTemplate(final UriInfo uriInfo, final String collection) {
        return uriInfo.getBaseUriBuilder().path(collection).path("{id}").toTemplate();
    }

    public ApiIndexLinksDto getLinks() {
        return links;
    }

    public Map<String, ResourceDescriptor> getResources() {
        return resources;
    }

    public void setResources(final Map<String, ResourceDescriptor> resources) {
        this.resources = resources;
    }

    /** One top-level collection: absolute {@code href} and its supported GET query params. */
    public static final class ResourceDescriptor {

        private String href;
        private String itemTemplate;
        private List<String> queryParams;

        /** Jackson / Bean Validation no-arg constructor. */
        public ResourceDescriptor() {
        }

        public static ResourceDescriptor of(
                final String href, final String itemTemplate, final List<String> queryParams) {
            final ResourceDescriptor descriptor = new ResourceDescriptor();
            descriptor.href = href;
            descriptor.itemTemplate = itemTemplate;
            descriptor.queryParams = queryParams;
            return descriptor;
        }

        public static ResourceDescriptor of(final String href, final List<String> queryParams) {
            return of(href, null, queryParams);
        }

        public String getHref() {
            return href;
        }

        public void setHref(final String href) {
            this.href = href;
        }

        public String getItemTemplate() {
            return itemTemplate;
        }

        public void setItemTemplate(final String itemTemplate) {
            this.itemTemplate = itemTemplate;
        }

        public List<String> getQueryParams() {
            return queryParams;
        }

        public void setQueryParams(final List<String> queryParams) {
            this.queryParams = queryParams;
        }
    }
}
