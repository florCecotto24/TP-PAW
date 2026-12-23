package ar.edu.itba.paw.webapp.filter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

import javax.servlet.FilterChain;
import javax.servlet.ServletContext;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

import ar.edu.itba.paw.webapp.security.ContentSecurityPolicy;

/**
 * Serves {@code index.html} for SPA deep-links before Jersey rejects unknown HTML paths,
 * and routes static assets straight to the container's {@code default} servlet before Jersey.
 * Vendor JSON ({@code Accept: application/vnd.paw.*}) and binary sub-resources ({@code image/*},
 * {@code video/*}, etc.) pass through to Jersey unchanged.
 * An unknown page also gets the shell, with a 200: only the router of the SPA knows which routes exist, and it
 * shows the not-found page.
 */
public final class SpaFallbackFilter extends OncePerRequestFilter {

    private static final String INDEX_HTML = "/index.html";
    private static final String VND_PAW_ACCEPT_PREFIX = "application/vnd.paw.";

    @Override
    protected void doFilterInternal(final HttpServletRequest request,
                                    final HttpServletResponse response,
                                    final FilterChain filterChain) throws ServletException, IOException {
        if (isStaticAsset(request)) {
            // Pass through so UnconditionalCacheFilter can set Cache-Control on REQUEST.
            filterChain.doFilter(request, response);
            return;
        }

        if (!"GET".equalsIgnoreCase(request.getMethod())
                || isApiRequest(request)
                || !acceptsHtmlDocument(request)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (indexExists(request.getServletContext())) {
            // The browser may keep the shell but has to revalidate it: its URL never changes, while the names of the
            // hashed /public files it loads change with each build.
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
            // Security headers for HTML navigations: SpaFallbackFilter runs before Spring Security,
            // so WebAuthConfig headers never reach the shell / deep-link forwards.
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("X-Frame-Options", "DENY");
            response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
            response.setHeader("Content-Security-Policy", ContentSecurityPolicy.DIRECTIVES);
            request.getRequestDispatcher(INDEX_HTML).forward(request, response);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private static boolean isApiRequest(final HttpServletRequest request) {
        final String path = staticAssetPath(request);
        if (path.equals("/api") || path.startsWith("/api/")) {
            return true;
        }
        final String accept = request.getHeader(HttpHeaders.ACCEPT);
        return accept != null && accept.contains(VND_PAW_ACCEPT_PREFIX);
    }

    /**
     * {@code <img>} / {@code <video>} and other byte endpoints use {@code image/*} (not {@code text/html}).
     * Only browser navigations should receive the SPA shell.
     */
    private static boolean acceptsHtmlDocument(final HttpServletRequest request) {
        final String accept = request.getHeader(HttpHeaders.ACCEPT);
        if (accept == null || accept.isBlank()) {
            return false;
        }
        return accept.contains("text/html") || accept.contains("application/xhtml+xml");
    }

    private static boolean isStaticAsset(final HttpServletRequest request) {
        final String path = staticAssetPath(request);
        return path.startsWith("/public/") || path.startsWith("/WEB-INF/");
    }

    private static String staticAssetPath(final HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    private static boolean indexExists(final ServletContext servletContext) {
        final String realPath = servletContext.getRealPath(INDEX_HTML);
        if (realPath == null) {
            return servletContext.getResourceAsStream(INDEX_HTML) != null;
        }
        return Files.exists(Paths.get(realPath));
    }
}
