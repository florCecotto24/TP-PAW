package ar.edu.itba.paw.webapp.security.auth;

import javax.servlet.http.HttpServletRequest;

import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Matches the admin moderation queue of the catalog: the brands ({@code /api/brands}) or the models of one
 * ({@code /api/brands/{id}/models}) that are pending, with {@code validated=false}, and the brands that have pending
 * models, with {@code pendingModels=true}, in any case. The resource answers any other text with a {@code 400}, so
 * it needs no session. Every method matches ({@code HEAD} would leak the
 * {@code X-Total-Count}), and so does the trailing slash, which Jersey serves as the same collection.
 */
public final class PendingCatalogRequestMatcher implements RequestMatcher {

    private static final RequestMatcher BRANDS = new OrRequestMatcher(
            new AntPathRequestMatcher("/api/brands"),
            new AntPathRequestMatcher("/api/brands/"));
    private static final RequestMatcher MODELS = new OrRequestMatcher(
            new AntPathRequestMatcher("/api/brands/*/models"),
            new AntPathRequestMatcher("/api/brands/*/models/"));

    @Override
    public boolean matches(final HttpServletRequest request) {
        final boolean asksForPending = "false".equalsIgnoreCase(request.getParameter("validated"));
        final boolean asksForPendingModels = "true".equalsIgnoreCase(request.getParameter("pendingModels"));
        return (asksForPending || asksForPendingModels) && BRANDS.matches(request)
                || asksForPending && MODELS.matches(request);
    }
}
