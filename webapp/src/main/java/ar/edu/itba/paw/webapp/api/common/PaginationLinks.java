package ar.edu.itba.paw.webapp.api.common;

import java.util.Collection;

import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

/**
 * The answers of the paginated collections: the {@value #TOTAL_COUNT_HEADER} header and the RFC 5988 {@code Link}
 * headers ({@code rel=first|prev|next|last}).
 */
public final class PaginationLinks {

    /** How many items the whole collection has, not only the page. */
    public static final String TOTAL_COUNT_HEADER = "X-Total-Count";

    private PaginationLinks() {
    }

    public static void add(
            final Response.ResponseBuilder builder,
            final UriInfo uriInfo,
            final int page,
            final int pageSize,
            final int totalItems) {
        if (totalItems <= 0) {
            return;
        }
        final int totalPages = Math.max(1, (int) Math.ceil((double) totalItems / pageSize));
        // Absolute, built from the request URI like every links.* in the DTOs (UriInfo), so the
        // client gets one kind of URI everywhere.
        UriBuilder base = UriBuilder.fromUri(uriInfo.getRequestUri());
        base = base.replaceQueryParam("page", (Object[]) null)
                .replaceQueryParam("pageSize", (Object[]) null);

        builder.link(buildPageLink(base, 1, pageSize), "first");
        builder.link(buildPageLink(base, totalPages, pageSize), "last");

        if (page > 1) {
            // Past the end, the previous page with items is the last one.
            builder.link(buildPageLink(base, Math.min(page - 1, totalPages), pageSize), "prev");
        }
        if (page < totalPages) {
            builder.link(buildPageLink(base, page + 1, pageSize), "next");
        }
    }

    /**
     * The answer for a page with no items: a 204, which carries {@code first}, {@code last} and {@code prev} when the
     * collection has items on earlier pages, so a client past the end can go back.
     */
    public static Response emptyPage(
            final UriInfo uriInfo,
            final int page,
            final int pageSize,
            final long totalItems) {
        final Response.ResponseBuilder builder = Response.noContent();
        add(builder, uriInfo, page, pageSize, (int) totalItems);
        return builder.build();
    }

    /**
     * The answer for one page of a collection: a 200 with its items, the {@value #TOTAL_COUNT_HEADER} header and the
     * page links, or the 204 of {@link #emptyPage} when the page has no items. The {@code @Produces} of the resource
     * method says the media type of the body.
     */
    public static Response page(
            final GenericEntity<? extends Collection<?>> items,
            final UriInfo uriInfo,
            final int page,
            final int pageSize,
            final long totalItems) {
        return page(items, null, uriInfo, page, pageSize, totalItems);
    }

    /** Like the other {@code page}, naming the media type of the body; {@code null} leaves it to the resource. */
    public static Response page(
            final GenericEntity<? extends Collection<?>> items,
            final String mediaType,
            final UriInfo uriInfo,
            final int page,
            final int pageSize,
            final long totalItems) {
        if (items.getEntity().isEmpty()) {
            return emptyPage(uriInfo, page, pageSize, totalItems);
        }
        final Response.ResponseBuilder builder = Response.ok(items).header(TOTAL_COUNT_HEADER, totalItems);
        if (mediaType != null) {
            builder.type(mediaType);
        }
        add(builder, uriInfo, page, pageSize, (int) totalItems);
        return builder.build();
    }

    private static String buildPageLink(final UriBuilder base, final int page, final int pageSize) {
        return base.clone()
                .queryParam("page", page)
                .queryParam("pageSize", pageSize)
                .build()
                .toString();
    }
}
