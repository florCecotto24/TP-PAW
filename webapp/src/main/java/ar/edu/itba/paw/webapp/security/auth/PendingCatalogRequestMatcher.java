package ar.edu.itba.paw.webapp.security.auth;

import javax.servlet.http.HttpServletRequest;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Matches the admin moderation queue of the catalog: {@code GET /api/brands} or {@code GET /api/models} asking
 * for pending entries. Jersey reads any {@code validated} value other than {@code true} as {@code false}, so
 * every such value matches, not only the literal {@code false}.
 */
public final class PendingCatalogRequestMatcher implements RequestMatcher {

    private static final RequestMatcher CATALOG_COLLECTIONS = new OrRequestMatcher(
            new AntPathRequestMatcher("/api/brands", HttpMethod.GET.name()),
            new AntPathRequestMatcher("/api/models", HttpMethod.GET.name()));

    @Override
    public boolean matches(final HttpServletRequest request) {
        final String validated = request.getParameter("validated");
        return validated != null && !"true".equalsIgnoreCase(validated) && CATALOG_COLLECTIONS.matches(request);
    }
}
