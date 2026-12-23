package ar.edu.itba.paw.models.pagination;

/**
 * Non-instantiable helper: how many pages a collection has, for {@link ar.edu.itba.paw.models.dto.Page}.
 */
public final class UiPaging {

    private UiPaging() {
    }

    /** Same rule as {@code Page#getTotalPages()} for non-empty page size. */
    public static int totalPages(final long totalItems, final int pageSize) {
        if (pageSize < 1) {
            return 1;
        }
        return totalItems == 0 ? 1 : (int) Math.ceil((double) totalItems / pageSize);
    }
}
