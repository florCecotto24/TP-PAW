package ar.edu.itba.paw.webapp.form.common;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** Reads the query params that may be repeated ({@code ?status=pending&status=accepted}). */
public final class QueryTokens {

    private QueryTokens() {
    }

    /** The distinct values of a repeated param. A blank token counts as absent. */
    public static <E> List<E> parsed(final List<String> tokens, final Function<String, E> parser) {
        return tokens == null
                ? List.of()
                : tokens.stream()
                        .filter(token -> token != null && !token.isBlank())
                        .map(parser)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
    }
}
