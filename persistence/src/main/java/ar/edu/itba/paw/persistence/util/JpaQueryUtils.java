package ar.edu.itba.paw.persistence.util;

import java.util.Map;

import javax.persistence.Query;

public final class JpaQueryUtils {

    private JpaQueryUtils() {}

    public static Query bindParams(final Query q, final Map<String, Object> params) {
        params.forEach(q::setParameter);
        return q;
    }

    /**
     * Escapes {@code \}, {@code %} and {@code _} so the text matches literally in a {@code LIKE ... ESCAPE '\'}:
     * a search for {@code 50%} or {@code a_b} must not act as a wildcard.
     */
    public static String escapeLike(final String raw) {
        return raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
