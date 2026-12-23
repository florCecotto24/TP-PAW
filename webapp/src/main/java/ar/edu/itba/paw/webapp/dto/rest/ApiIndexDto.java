package ar.edu.itba.paw.webapp.dto.rest;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.ws.rs.HttpMethod;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import com.fasterxml.jackson.annotation.JsonInclude;

import ar.edu.itba.paw.webapp.api.common.BinaryMediaTypes;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;

/**
 * HATEOAS API entry point ({@code GET /api/}). Exposes typed {@code links} for navigation and a
 * {@code resources} map that describes every resource of the API, top-level or nested: where it is, its
 * {@code queryParams}, the body media types it {@code accepts} and the ones it can be read in.
 */
public final class ApiIndexDto {

    private static final String[] IMAGE = {BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG,
            BinaryMediaTypes.IMAGE_GIF, BinaryMediaTypes.IMAGE_WEBP};
    private static final String[] IMAGE_OR_PDF = {BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG,
            BinaryMediaTypes.IMAGE_GIF, BinaryMediaTypes.IMAGE_WEBP, BinaryMediaTypes.APPLICATION_PDF};
    private static final String[] IMAGE_OR_VIDEO = {BinaryMediaTypes.IMAGE_JPEG, BinaryMediaTypes.IMAGE_PNG,
            BinaryMediaTypes.IMAGE_GIF, BinaryMediaTypes.IMAGE_WEBP, BinaryMediaTypes.VIDEO_MP4,
            BinaryMediaTypes.VIDEO_WEBM, BinaryMediaTypes.VIDEO_QUICKTIME};
    private static final String[] ATTACHMENT = {BinaryMediaTypes.IMAGE_ANY, BinaryMediaTypes.VIDEO_ANY,
            BinaryMediaTypes.APPLICATION_PDF, BinaryMediaTypes.MS_WORD, BinaryMediaTypes.MS_WORD_OPENXML,
            BinaryMediaTypes.MS_EXCEL, BinaryMediaTypes.MS_EXCEL_OPENXML, BinaryMediaTypes.MS_POWERPOINT,
            BinaryMediaTypes.MS_POWERPOINT_OPENXML, MediaType.TEXT_PLAIN, BinaryMediaTypes.APPLICATION_ZIP,
            BinaryMediaTypes.APPLICATION_X_ZIP, MediaType.APPLICATION_OCTET_STREAM};

    private ApiIndexLinksDto links;
    private Map<String, ResourceDescriptor> resources = new LinkedHashMap<>();

    private ApiIndexDto() {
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
                href(uriInfo, "neighborhoods"));

        dto.describe("config", ResourceDescriptor.at(uriInfo, "config")
                .representations(VndMediaType.CLIENT_CONFIG_V1_JSON));
        dto.describeUsers(uriInfo);
        dto.describeCars(uriInfo);
        dto.describeReservations(uriInfo);
        dto.describeReviews(uriInfo);
        dto.describeCatalog(uriInfo);

        return dto;
    }

    private void describeUsers(final UriInfo uriInfo) {
        describe("users", ResourceDescriptor.at(uriInfo, "users")
                .items("{id}", VndMediaType.USER_V1_JSON, VndMediaType.USER_CONTACT_V1_JSON,
                        VndMediaType.USER_PRIVATE_V1_JSON)
                .queryParams("page", "pageSize", "blocked", "role", "q", "email")
                .accepts(HttpMethod.POST, VndMediaType.USER_CREATE_V1_JSON,
                        VndMediaType.USER_PASSWORD_RESET_V1_JSON, VndMediaType.USER_VERIFICATION_CODE_V1_JSON)
                .accepts(HttpMethod.PATCH, VndMediaType.USER_PRIVATE_V1_JSON)
                .representations(VndMediaType.USER_PRIVATE_LIST_V1_JSON));
        describe("profile-picture", ResourceDescriptor.at(uriInfo, "users/{id}/profile-picture")
                .queryParams("size", "v")
                .accepts(HttpMethod.PUT, IMAGE)
                .representations(IMAGE));
        describe("documents", ResourceDescriptor.at(uriInfo, "users/{id}/documents/{documentType}")
                .accepts(HttpMethod.PUT, IMAGE_OR_PDF)
                .representations(IMAGE_OR_PDF));
        describe("favorites", ResourceDescriptor.at(uriInfo, "users/{id}/favorites")
                .items("{carId}", VndMediaType.FAVORITE_V1_JSON)
                .queryParams("car", "page", "pageSize")
                .accepts(HttpMethod.POST, VndMediaType.FAVORITE_V1_JSON)
                .representations(VndMediaType.FAVORITE_LIST_V1_JSON));
    }

    private void describeCars(final UriInfo uriInfo) {
        describe("cars", ResourceDescriptor.at(uriInfo, "cars")
                .items("{id}", VndMediaType.CAR_V1_JSON, VndMediaType.CAR_SUMMARY_V1_JSON,
                        VndMediaType.CAR_PRIVATE_V1_JSON)
                .queryParams("page", "pageSize", "q", "owner", "similarTo", "favoriteOf", "category", "transmission",
                        "powertrain", "priceMin", "priceMax", "priceMarket", "rating", "neighborhood", "from",
                        "until", "flexible", "flexMonth", "flexDays", "status", "sort")
                .acceptsPart("car", VndMediaType.CAR_CREATE_V1_JSON)
                .acceptsPart("pictures", IMAGE_OR_VIDEO)
                .acceptsPart("insurance", IMAGE_OR_PDF)
                .accepts(HttpMethod.PATCH, VndMediaType.CAR_V1_JSON)
                .representations(VndMediaType.CAR_SUMMARY_LIST_V1_JSON, VndMediaType.CAR_PRIVATE_LIST_V1_JSON));
        describe("pictures", ResourceDescriptor.at(uriInfo, "cars/{id}/pictures")
                .items("{pictureId}", VndMediaType.PICTURE_V1_JSON, BinaryMediaTypes.IMAGE_JPEG,
                        BinaryMediaTypes.IMAGE_PNG, BinaryMediaTypes.IMAGE_GIF, BinaryMediaTypes.IMAGE_WEBP,
                        BinaryMediaTypes.VIDEO_MP4, BinaryMediaTypes.VIDEO_WEBM, BinaryMediaTypes.VIDEO_QUICKTIME)
                .queryParams("page", "pageSize")
                .itemQueryParams("size")
                .acceptsPart("file", IMAGE_OR_VIDEO)
                .representations(VndMediaType.PICTURE_LIST_V1_JSON));
        describe("insurance", ResourceDescriptor.at(uriInfo, "cars/{id}/insurance")
                .accepts(HttpMethod.PUT, IMAGE_OR_PDF)
                .representations(IMAGE_OR_PDF));
        describe("availabilities", ResourceDescriptor.at(uriInfo, "cars/{id}/availabilities")
                .items("{availabilityId}", VndMediaType.AVAILABILITY_V1_JSON,
                        VndMediaType.AVAILABILITY_PRIVATE_V1_JSON)
                .queryParams("from", "until", "page", "pageSize")
                .accepts(HttpMethod.POST, VndMediaType.AVAILABILITY_V1_JSON)
                .accepts(HttpMethod.PATCH, VndMediaType.AVAILABILITY_V1_JSON)
                .representations(VndMediaType.AVAILABILITY_LIST_V1_JSON));
        describe("bookable-segments", ResourceDescriptor.at(uriInfo, "cars/{id}/bookable-segments")
                .queryParams("from", "until", "offered")
                .representations(VndMediaType.BOOKABLE_SEGMENT_LIST_V1_JSON));
        describe("earnings", ResourceDescriptor.at(uriInfo, "cars/{id}/earnings")
                .representations(VndMediaType.CAR_EARNINGS_V1_JSON));
    }

    private void describeReservations(final UriInfo uriInfo) {
        describe("reservations", ResourceDescriptor.at(uriInfo, "reservations")
                .items("{id}", VndMediaType.RESERVATION_V1_JSON, VndMediaType.RESERVATION_SUMMARY_V1_JSON)
                .queryParams("page", "pageSize", "rider", "owner", "car", "status", "q", "category", "transmission",
                        "powertrain", "priceMin", "priceMax", "rating", "sort")
                .accepts(HttpMethod.POST, VndMediaType.RESERVATION_CREATE_V1_JSON)
                .accepts(HttpMethod.PATCH, VndMediaType.RESERVATION_V1_JSON)
                .representations(VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON));
        describe("payment-receipt", ResourceDescriptor.at(uriInfo, "reservations/{id}/payment-receipt")
                .accepts(HttpMethod.PUT, IMAGE_OR_PDF)
                .representations(IMAGE_OR_PDF));
        describe("refund-receipt", ResourceDescriptor.at(uriInfo, "reservations/{id}/refund-receipt")
                .accepts(HttpMethod.PUT, IMAGE_OR_PDF)
                .representations(IMAGE_OR_PDF));
        describe("messages", ResourceDescriptor.at(uriInfo, "reservations/{id}/messages")
                .items("{messageId}", VndMediaType.MESSAGE_V1_JSON)
                .queryParams("page", "pageSize", "after")
                .acceptsPart("body", MediaType.TEXT_PLAIN)
                .acceptsPart("file", ATTACHMENT)
                .accepts(HttpMethod.PATCH, VndMediaType.MESSAGE_V1_JSON)
                .representations(VndMediaType.MESSAGE_LIST_V1_JSON));
        describe("message-attachment",
                ResourceDescriptor.at(uriInfo, "reservations/{id}/messages/{messageId}/attachment")
                        .representations(ATTACHMENT));
    }

    private void describeReviews(final UriInfo uriInfo) {
        describe("reviews", ResourceDescriptor.at(uriInfo, "reviews")
                .items("{id}", VndMediaType.REVIEW_V1_JSON)
                .queryParams("car", "recipient", "recipientRole", "reservation", "page", "pageSize")
                .acceptsPart("reservationUri", MediaType.TEXT_PLAIN)
                .acceptsPart("rating", MediaType.TEXT_PLAIN)
                .acceptsPart("comment", MediaType.TEXT_PLAIN)
                .acceptsPart("image", IMAGE)
                .representations(VndMediaType.REVIEW_LIST_V1_JSON));
        describe("review-image", ResourceDescriptor.at(uriInfo, "reviews/{id}/image")
                .queryParams("size")
                .representations(IMAGE));
    }

    private void describeCatalog(final UriInfo uriInfo) {
        describe("brands", ResourceDescriptor.at(uriInfo, "brands")
                .items("{id}", VndMediaType.BRAND_V1_JSON)
                .queryParams("validated", "pendingModels", "page", "pageSize")
                .accepts(HttpMethod.POST, VndMediaType.BRAND_V1_JSON)
                .accepts(HttpMethod.PATCH, VndMediaType.BRAND_V1_JSON)
                .representations(VndMediaType.BRAND_LIST_V1_JSON));
        describe("models", ResourceDescriptor.at(uriInfo, "brands/{id}/models")
                .items("{modelId}", VndMediaType.MODEL_V1_JSON)
                .queryParams("validated", "page", "pageSize")
                .accepts(HttpMethod.POST, VndMediaType.MODEL_V1_JSON)
                .accepts(HttpMethod.PATCH, VndMediaType.MODEL_V1_JSON)
                .representations(VndMediaType.MODEL_LIST_V1_JSON));
        describe("price-insight", ResourceDescriptor.at(uriInfo, "brands/{id}/models/{modelId}/price-insight")
                .queryParams("excludeCar")
                .representations(VndMediaType.PRICE_MARKET_INSIGHT_V1_JSON));
        describe("neighborhoods", ResourceDescriptor.at(uriInfo, "neighborhoods")
                .items("{id}", VndMediaType.NEIGHBORHOOD_V1_JSON)
                .queryParams("page", "pageSize")
                .representations(VndMediaType.NEIGHBORHOOD_LIST_V1_JSON));
    }

    private void describe(final String name, final ResourceDescriptor.Builder descriptor) {
        resources.put(name, descriptor.build());
    }

    private static String href(final UriInfo uriInfo, final String collection) {
        return uriInfo.getBaseUriBuilder().path(collection).build().toString();
    }

    public ApiIndexLinksDto getLinks() {
        return links;
    }

    public Map<String, ResourceDescriptor> getResources() {
        return resources;
    }

    /**
     * One resource: a collection with its items, or a single one such as an insurance file. A top-level one has an
     * absolute {@code href}; a nested one, the {@code hrefTemplate} its parent's links fill in.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static final class ResourceDescriptor {

        private final String href;
        private final String hrefTemplate;
        private final String itemTemplate;
        private final List<String> queryParams;
        private final List<String> itemQueryParams;
        private final Map<String, List<String>> accepts;
        private final Map<String, List<String>> formParts;
        private final List<String> representations;
        private final List<String> itemRepresentations;

        private ResourceDescriptor(final Builder builder) {
            final String template = builder.uri.toTemplate();
            final boolean nested = template.contains("{");
            this.href = nested ? null : template;
            this.hrefTemplate = nested ? template : null;
            this.itemTemplate = builder.itemTemplate;
            this.queryParams = builder.queryParams;
            this.itemQueryParams = builder.itemQueryParams;
            this.accepts = builder.accepts;
            this.formParts = builder.formParts.isEmpty() ? null : builder.formParts;
            this.representations = builder.representations;
            this.itemRepresentations = builder.itemRepresentations;
        }

        private static Builder at(final UriInfo uriInfo, final String path) {
            return new Builder(uriInfo.getBaseUriBuilder().path(path));
        }

        public String getHref() {
            return href;
        }

        public String getHrefTemplate() {
            return hrefTemplate;
        }

        public String getItemTemplate() {
            return itemTemplate;
        }

        public List<String> getQueryParams() {
            return queryParams;
        }

        public List<String> getItemQueryParams() {
            return itemQueryParams;
        }

        public Map<String, List<String>> getAccepts() {
            return accepts;
        }

        public Map<String, List<String>> getFormParts() {
            return formParts;
        }

        public List<String> getRepresentations() {
            return representations;
        }

        public List<String> getItemRepresentations() {
            return itemRepresentations;
        }

        private static final class Builder {

            private final UriBuilder uri;
            private final Map<String, List<String>> accepts = new LinkedHashMap<>();
            private final Map<String, List<String>> formParts = new LinkedHashMap<>();
            private String itemTemplate;
            private List<String> queryParams = List.of();
            private List<String> itemQueryParams;
            private List<String> representations;
            private List<String> itemRepresentations;

            private Builder(final UriBuilder uri) {
                this.uri = uri;
            }

            /** The items of a collection: the segment that identifies one and the media types it is read in. */
            private Builder items(final String segment, final String... mediaTypes) {
                this.itemTemplate = uri.clone().path(segment).toTemplate();
                this.itemRepresentations = List.of(mediaTypes);
                return this;
            }

            private Builder queryParams(final String... names) {
                this.queryParams = List.of(names);
                return this;
            }

            private Builder itemQueryParams(final String... names) {
                this.itemQueryParams = List.of(names);
                return this;
            }

            private Builder accepts(final String verb, final String... mediaTypes) {
                this.accepts.put(verb, List.of(mediaTypes));
                return this;
            }

            /** A part of the multipart form its {@code POST} takes. */
            private Builder acceptsPart(final String name, final String... mediaTypes) {
                this.formParts.put(name, List.of(mediaTypes));
                return accepts(HttpMethod.POST, MediaType.MULTIPART_FORM_DATA);
            }

            private Builder representations(final String... mediaTypes) {
                this.representations = List.of(mediaTypes);
                return this;
            }

            private ResourceDescriptor build() {
                return new ResourceDescriptor(this);
            }
        }
    }
}
