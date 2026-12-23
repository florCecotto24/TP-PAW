package ar.edu.itba.paw.webapp.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.servlet.FilterChain;
import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class UnconditionalCacheFilterTest {

    private static final String IMMUTABLE = "public, max-age=31536000, immutable";

    private final UnconditionalCacheFilter filter = new UnconditionalCacheFilter();

    @Test
    void testAFoundAssetIsCachedAsImmutable() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/app-1a2b.js"), response, (req, res) -> { });

        // 3.Assert
        assertEquals(IMMUTABLE, response.getHeader("Cache-Control"));
    }

    @Test
    void testAHeadOfAnAssetAnswersTheCacheOfItsGet() throws Exception {
        // 1.Arrange
        final MockHttpServletRequest head = get("/public/app-1a2b.js");
        head.setMethod("HEAD");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(head, response, (req, res) -> { });

        // 3.Assert
        assertEquals(IMMUTABLE, response.getHeader("Cache-Control"));
    }

    @Test
    void testAMissingAssetIsNotCached() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final FilterChain notFound = (req, res) -> ((HttpServletResponse) res).sendError(404);

        // 2.Act
        filter.doFilter(get("/public/missing.js"), response, notFound);

        // 3.Assert
        assertEquals("no-store", response.getHeader("Cache-Control"));
    }

    @Test
    void testANotModifiedAssetKeepsTheImmutableCache() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final FilterChain notModified = (req, res) -> ((HttpServletResponse) res).setStatus(304);

        // 2.Act
        filter.doFilter(get("/public/app-1a2b.js"), response, notModified);

        // 3.Assert
        assertEquals(IMMUTABLE, response.getHeader("Cache-Control"));
    }

    @Test
    void testTheShellIsRevalidated() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/index.html"), response, (req, res) -> { });

        // 3.Assert
        assertEquals("no-cache", response.getHeader("Cache-Control"));
    }

    private static MockHttpServletRequest get(final String path) {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/paw-2026a-08" + path);
        request.setContextPath("/paw-2026a-08");
        return request;
    }
}
