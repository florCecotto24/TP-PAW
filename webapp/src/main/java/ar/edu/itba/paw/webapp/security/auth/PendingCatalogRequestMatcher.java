package ar.edu.itba.paw.webapp.security.auth;

import javax.servlet.http.HttpServletRequest;

import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Matches the admin moderation queue of the catalog: {@code /api/brands} or {@code /api/models} asking for
 * pending entries. Jersey reads any {@code validated} value other than {@code true} as {@code false}, so every
 * such value matches, not only the literal {@code false}. Every method matches ({@code HEAD} would leak the
 * {@code X-Total-Count}), and so does the trailing slash, which Jersey serves as the same collection.
 */
public final class PendingCatalogRequestMatcher implements RequestMatcher {

    private static final RequestMatcher CATALOG_COLLECTIONS = new OrRequestMatcher(
            new AntPathRequestMatcher("/api/brands"),
            new AntPathRequestMatcher("/api/brands/"),
            new AntPathRequestMatcher("/api/models"),
            new AntPathRequestMatcher("/api/models/"));

    @Override
    public boolean matches(final HttpServletRequest request) {
        final String validated = request.getParameter("validated");
        return validated != null && !"true".equalsIgnoreCase(validated) && CATALOG_COLLECTIONS.matches(request);
    }
}
