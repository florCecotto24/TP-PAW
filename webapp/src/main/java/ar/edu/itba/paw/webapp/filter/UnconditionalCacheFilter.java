package ar.edu.itba.paw.webapp.filter;

import java.io.IOException;

import javax.servlet.FilterChain;
import javax.servlet.RequestDispatcher;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Cache-Control for revved SPA assets ({@code /public}, including images imported by the SPA) and the SPA shell.
 * Mapped for {@code REQUEST} and {@code FORWARD} so deep-link forwards to {@code /index.html}
 * still receive {@code no-cache}.
 */
public final class UnconditionalCacheFilter extends OncePerRequestFilter {

    private static final int REVVED_MAX_AGE = 31536000;

    @Override
    protected void doFilterInternal(final HttpServletRequest request,
                                    final HttpServletResponse response,
                                    final FilterChain filterChain) throws ServletException, IOException {
        // HEAD answers the same headers as GET.
        if (HttpMethod.GET.matches(request.getMethod()) || HttpMethod.HEAD.matches(request.getMethod())) {
            final String path = effectivePath(request);
            if (path.startsWith("/public/")) {
                response.setHeader(HttpHeaders.CACHE_CONTROL,
                        String.format("public, max-age=%d, immutable", REVVED_MAX_AGE));
                // The header has to go before the chain, which commits the response; a missing asset must
                // not be kept for a year, so an error status takes it back.
                filterChain.doFilter(request, new UncachedErrorResponse(response));
                return;
            }
            if ("/index.html".equals(path) || "/".equals(path) || path.isEmpty()) {
                response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
            }
        }
        filterChain.doFilter(request, response);
    }

    /** Replaces the asset's {@code Cache-Control} with {@code no-store} when the status is an error. */
    private static final class UncachedErrorResponse extends HttpServletResponseWrapper {

        UncachedErrorResponse(final HttpServletResponse response) {
            super(response);
        }

        @Override
        public void setStatus(final int status) {
            dropCacheOnError(status);
            super.setStatus(status);
        }

        @Override
        public void sendError(final int status) throws IOException {
            dropCacheOnError(status);
            super.sendError(status);
        }

        @Override
        public void sendError(final int status, final String message) throws IOException {
            dropCacheOnError(status);
            super.sendError(status, message);
        }

        private void dropCacheOnError(final int status) {
            if (status >= HttpServletResponse.SC_BAD_REQUEST) {
                setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            }
        }
    }

    private static String effectivePath(final HttpServletRequest request) {
        final boolean forwarded = request.getAttribute(RequestDispatcher.FORWARD_REQUEST_URI) != null;
        final String contextPath = request.getContextPath() != null ? request.getContextPath() : "";
        String path = forwarded && request.getServletPath() != null
                ? request.getServletPath()
                : request.getRequestURI();
        if (!contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        return path;
    }
}
