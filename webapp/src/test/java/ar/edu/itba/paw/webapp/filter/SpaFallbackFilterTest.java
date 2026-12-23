package ar.edu.itba.paw.webapp.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

class SpaFallbackFilterTest {

    private static final String CONTEXT_PATH = "/paw-2026a-08";
    private static final String HTML = "text/html,application/xhtml+xml";

    private final SpaFallbackFilter filter = new SpaFallbackFilter();

    @ParameterizedTest
    @CsvSource({"/search", "/my-reservations/7", "/a-page-that-does-not-exist"})
    void testAPageOfTheAppAnswersItsShell(final String path) throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(request("GET", path, HTML), response, (req, res) -> { });

        // 3.Assert
        assertEquals("/index.html", response.getForwardedUrl());
    }

    @Test
    void testTheShellIsRevalidatedOnEachVisit() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(request("GET", "/search", HTML), response, (req, res) -> { });

        // 3.Assert
        assertEquals("no-cache", response.getHeader("Cache-Control"));
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/cars, 'text/html'",
            "GET, /search, 'application/vnd.paw.car.v1+json'",
            "GET, /search, 'image/*'",
            "GET, /public/app-1a2b.js, 'text/html'",
            "POST, /search, 'text/html'"})
    void testAnythingElseGoesOnToTheServer(final String method, final String path, final String accept)
            throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(request(method, path, accept), response, (req, res) -> { });

        // 3.Assert
        assertNull(response.getForwardedUrl());
    }

    private static MockHttpServletRequest request(final String method, final String path, final String accept) {
        final MockHttpServletRequest request =
                new MockHttpServletRequest(new ContextWithShell(), method, CONTEXT_PATH + path);
        request.setContextPath(CONTEXT_PATH);
        request.addHeader("Accept", accept);
        return request;
    }

    /** A webapp whose only file is the shell. */
    private static final class ContextWithShell extends MockServletContext {

        @Override
        public String getRealPath(final String path) {
            return null;
        }

        @Override
        public InputStream getResourceAsStream(final String path) {
            return "/index.html".equals(path) ? new ByteArrayInputStream(new byte[0]) : null;
        }
    }
}
