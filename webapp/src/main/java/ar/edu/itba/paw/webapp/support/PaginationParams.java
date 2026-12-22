package ar.edu.itba.paw.webapp.support;

import javax.ws.rs.BadRequestException;

import ar.edu.itba.paw.exception.MessageKeys;

/**
 * Resolved pagination query params for a single collection request (1-based {@code page} and
 * {@code pageSize}). Controllers pass {@link #getZeroBasedPage()} to services/DAOs.
 *
 * A {@code pageSize} below 1 or above the collection's maximum is a {@code 400}
 * ({@code error.invalidPageSize}), never silently replaced: the client gets the size it asked for or
 * an error. Without {@code pageSize} the collection's default applies. The maximum comes from the
 * properties of each collection, so it is checked here and not with a {@code @Max} on each param.
 *
 * {@code page} is also capped so {@code (page - 1) * pageSize} cannot overflow a 32-bit DAO
 * {@code OFFSET} (malicious {@code ?page=30000000} → empty page, not SQL error / 500).
 */
public final class PaginationParams {

    private final int page;
    private final int pageSize;

    private PaginationParams(final int page, final int pageSize) {
        this.page = page;
        this.pageSize = pageSize;
    }

    public static PaginationParams resolve(
            final int page,
            final Integer pageSizeParam,
            final int defaultPageSize,
            final int maxPageSize) {
        final int safeMax = Math.max(1, maxPageSize);
        if (pageSizeParam != null && (pageSizeParam < 1 || pageSizeParam > safeMax)) {
            throw new BadRequestException(MessageKeys.ERROR_INVALID_PAGE_SIZE);
        }
        final int pageSize = pageSizeParam != null
                ? pageSizeParam
                : Math.min(Math.max(1, defaultPageSize), safeMax);
        // Zero-based offset = (page - 1) * pageSize must fit in a signed 32-bit int.
        final int maxZeroBasedPage = Integer.MAX_VALUE / pageSize;
        final int maxOneBasedPage = maxZeroBasedPage == Integer.MAX_VALUE
                ? Integer.MAX_VALUE
                : maxZeroBasedPage + 1;
        if (page < 1) {
            throw new BadRequestException(MessageKeys.ERROR_INVALID_PAGE);
        }
        final int safePage = Math.min(page, maxOneBasedPage);
        return new PaginationParams(safePage, pageSize);
    }

    /** 1-based page number sent on the wire ({@code Link} headers, {@code page} query param). */
    public int getPage() {
        return page;
    }

    /** Page size asked for, or the collection's default (also echoed in {@code Link}). */
    public int getPageSize() {
        return pageSize;
    }

    /** Zero-based page index for service/DAO APIs. */
    public int getZeroBasedPage() {
        return page - 1;
    }
}
