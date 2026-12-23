package ar.edu.itba.paw.webapp.dto.rest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.ws.rs.HttpMethod;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;

/**
 * HATEOAS API entry point ({@code GET /api/}). Exposes typed {@code links} for navigation and a
 * {@code resources} map ({@code href}, supported collection {@code queryParams}, the canonical
 * item URI template and the body media types each collection {@code accepts}).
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
                List.of("page", "pageSize", "blocked", "role", "q", "email"),
                accepts(
                        List.of(VndMediaType.USER_CREATE_V1_JSON, VndMediaType.USER_PASSWORD_RESET_V1_JSON,
                                VndMediaType.USER_VERIFICATION_CODE_V1_JSON),
                        List.of(VndMediaType.USER_PRIVATE_V1_JSON))));
        dto.resources.put("cars", ResourceDescriptor.of(href(uriInfo, "cars"), itemTemplate(uriInfo, "cars"),
                List.of("page", "pageSize", "q", "owner", "similarTo", "favoriteOf", "category", "transmission",
                        "powertrain", "priceMin", "priceMax", "priceMarket", "rating", "neighborhood", "from",
                        "until", "flexible", "flexMonth", "flexDays", "status", "sort"),
                accepts(
                        List.of(VndMediaType.CAR_V1_JSON, MediaType.MULTIPART_FORM_DATA),
                        List.of(VndMediaType.CAR_V1_JSON))));
        dto.resources.put("reservations", ResourceDescriptor.of(
                href(uriInfo, "reservations"), itemTemplate(uriInfo, "reservations"),
                List.of("page", "pageSize", "rider", "owner", "car", "status", "q",
                        "category", "transmission", "powertrain", "priceMin", "priceMax", "rating", "sort"),
                accepts(
                        List.of(VndMediaType.RESERVATION_CREATE_V1_JSON),
                        List.of(VndMediaType.RESERVATION_V1_JSON))));
        dto.resources.put("reviews", ResourceDescriptor.of(href(uriInfo, "reviews"), itemTemplate(uriInfo, "reviews"),
                List.of("car", "recipient", "reservation", "page", "pageSize"),
                accepts(List.of(MediaType.MULTIPART_FORM_DATA), List.of())));
        dto.resources.put("brands", ResourceDescriptor.of(href(uriInfo, "brands"), itemTemplate(uriInfo, "brands"),
                List.of("validated", "page", "pageSize"),
                accepts(List.of(VndMediaType.BRAND_V1_JSON), List.of(VndMediaType.BRAND_V1_JSON))));
        dto.resources.put("models", ResourceDescriptor.of(href(uriInfo, "models"), itemTemplate(uriInfo, "models"),
                List.of("brand", "validated", "page", "pageSize"),
                accepts(List.of(VndMediaType.MODEL_V1_JSON), List.of(VndMediaType.MODEL_V1_JSON))));
        dto.resources.put("neighborhoods", ResourceDescriptor.of(href(uriInfo, "neighborhoods"),
                itemTemplate(uriInfo, "neighborhoods"), List.of("page", "pageSize"), accepts(List.of(), List.of())));

        return dto;
    }

    private static String href(final UriInfo uriInfo, final String collection) {
        return uriInfo.getBaseUriBuilder().path(collection).build().toString();
    }

    private static String itemTemplate(final UriInfo uriInfo, final String collection) {
        return uriInfo.getBaseUriBuilder().path(collection).path("{id}").toTemplate();
    }

    /** {@code POST} goes to the collection and {@code PATCH} to its items; a verb without a body type is left out. */
    private static Map<String, List<String>> accepts(final List<String> postTypes, final List<String> patchTypes) {
        final Map<String, List<String>> typesByVerb = new LinkedHashMap<>();
        if (!postTypes.isEmpty()) {
            typesByVerb.put(HttpMethod.POST, postTypes);
        }
        if (!patchTypes.isEmpty()) {
            typesByVerb.put(HttpMethod.PATCH, patchTypes);
        }
        return typesByVerb;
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

    /** One top-level collection: absolute {@code href}, its GET query params and the body types it takes by verb. */
    public static final class ResourceDescriptor {

        private String href;
        private String itemTemplate;
        private List<String> queryParams;
        private Map<String, List<String>> accepts;

        /** Jackson / Bean Validation no-arg constructor. */
        public ResourceDescriptor() {
        }

        public static ResourceDescriptor of(
                final String href,
                final String itemTemplate,
                final List<String> queryParams,
                final Map<String, List<String>> accepts) {
            final ResourceDescriptor descriptor = new ResourceDescriptor();
            descriptor.href = href;
            descriptor.itemTemplate = itemTemplate;
            descriptor.queryParams = queryParams;
            descriptor.accepts = accepts;
            return descriptor;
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

        public Map<String, List<String>> getAccepts() {
            return accepts;
        }

        public void setAccepts(final Map<String, List<String>> accepts) {
            this.accepts = accepts;
        }
    }
}
