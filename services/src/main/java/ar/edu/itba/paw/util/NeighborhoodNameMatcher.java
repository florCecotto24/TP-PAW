package ar.edu.itba.paw.util;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

import ar.edu.itba.paw.models.domain.location.Neighborhood;

/**
 * Recognizes the neighborhood a search text names, tolerating typos (Levenshtein bounded).
 */
public final class NeighborhoodNameMatcher {

    private NeighborhoodNameMatcher() {
    }

    /**
     * Ids of the neighborhoods whose full name is the whole {@code query}, give or take {@code maxTypos} edits.
     * Case, accents and extra spaces do not count.
     */
    public static List<Long> idsNamedBy(
            final String query, final List<Neighborhood> neighborhoods, final int maxTypos) {
        if (query == null || query.isBlank() || neighborhoods == null || neighborhoods.isEmpty()) {
            return List.of();
        }
        final String text = normalize(query);
        return neighborhoods.stream()
                .filter(n -> Levenshtein.distance(text, normalize(n.getName())) <= maxTypos)
                .map(Neighborhood::getId)
                .toList();
    }

    private static String normalize(final String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .strip()
                .replaceAll("\\s+", " ");
    }
}
