package ar.edu.itba.paw.models.util.search;

/**
 * Order of a paginated list. The web layer reads it from the {@code sort} query param and each DAO turns it into the
 * columns of its own query.
 */
public enum SortOrder {
    NEWEST,
    OLDEST,
    PRICE_ASC,
    PRICE_DESC,
    RATING_DESC,
    NAME_ASC
}
