package ar.edu.itba.paw.persistence.support;

import java.util.List;

import javax.persistence.Query;

/** The result of a native query without an entity, which JPA only hands over as a raw list. */
public final class NativeRows {

    private NativeRows() {
    }

    /** The rows of a query that selects two columns or more. */
    @SuppressWarnings("unchecked") // Hibernate builds one Object[] per row when a native query selects several columns
    public static List<Object[]> of(final Query query) {
        return query.getResultList();
    }

    /**
     * The values of a query that selects one numeric column, such as the ids of a page. Paginated DAO methods read
     * those ids with SQL {@code LIMIT}/{@code OFFSET} and then load the entities by id with JPQL, so the page is
     * always cut in the database, whatever associations the second query fetches.
     */
    @SuppressWarnings("unchecked") // the driver reads every numeric column (INTEGER, BIGINT, NUMERIC) as a Number
    public static List<Number> numbers(final Query query) {
        return query.getResultList();
    }
}
