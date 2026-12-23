package ar.edu.itba.paw.webapp.api.common;

import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

/**
 * RFC 5988 {@code Link} pagination headers ({@code rel=first|prev|next|last}).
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

    private static String buildPageLink(final UriBuilder base, final int page, final int pageSize) {
        return base.clone()
                .queryParam("page", page)
                .queryParam("pageSize", pageSize)
                .build()
                .toString();
    }
}
