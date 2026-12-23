package ar.edu.itba.paw.webapp.filter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;

import javax.servlet.FilterChain;
import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class GzipFilterTest {

    private static final byte[] SCRIPT = ("const ryden = '" + "x".repeat(400) + "';").getBytes(StandardCharsets.UTF_8);
    private static final byte[] STYLE = ("body{color:#123}" + "a".repeat(400)).getBytes(StandardCharsets.UTF_8);
    private static final byte[] SHELL = ("<!doctype html><title>Ryden</title>" + "<!-- pad -->".repeat(40))
            .getBytes(StandardCharsets.UTF_8);

    private final GzipFilter filter = new GzipFilter();

    @Test
    void testJavascriptIsGzippedWhenTheClientAcceptsGzip() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.js", "gzip"), response, write("text/javascript", SCRIPT));

        // 3.Assert
        assertEquals("gzip", response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(SCRIPT, gunzip(response.getContentAsByteArray()));
        assertTrue(response.getContentAsByteArray().length < SCRIPT.length);
        assertEquals(response.getContentAsByteArray().length, response.getContentLength());
    }

    @Test
    void testCssIsGzippedWhenTheClientAcceptsGzip() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.css", "gzip, deflate, br"), response, write("text/css", STYLE));

        // 3.Assert
        assertEquals("gzip", response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(STYLE, gunzip(response.getContentAsByteArray()));
    }

    @Test
    void testTheHtmlShellIsGzippedWhenTheClientAcceptsGzip() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/index.html", "gzip"), response, write("text/html", SHELL));

        // 3.Assert
        assertEquals("gzip", response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(SHELL, gunzip(response.getContentAsByteArray()));
    }

    @Test
    void testADeepLinkShellIsGzippedWhenTheClientAcceptsGzip() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/search", "gzip"), response, write("text/html", SHELL));

        // 3.Assert
        assertEquals("gzip", response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(SHELL, gunzip(response.getContentAsByteArray()));
    }

    @Test
    void testJavascriptStaysUncompressedWithoutGzip() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.js", null), response, write("text/javascript", SCRIPT));

        // 3.Assert
        assertNull(response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(SCRIPT, response.getContentAsByteArray());
    }

    @Test
    void testGzipQualityZeroLeavesJavascriptUncompressed() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.js", "gzip;q=0, deflate"), response, write("text/javascript", SCRIPT));

        // 3.Assert
        assertNull(response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(SCRIPT, response.getContentAsByteArray());
    }

    @Test
    void testACompressibleAssetVariesOnAcceptEncoding() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.js", "gzip"), response, write("text/javascript", SCRIPT));

        // 3.Assert
        assertTrue(response.getHeader(HttpHeaders.VARY).contains("Accept-Encoding"));
    }

    @Test
    void testAnUncompressedJavascriptStillVariesOnAcceptEncoding() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.js", null), response, write("text/javascript", SCRIPT));

        // 3.Assert
        assertTrue(response.getHeader(HttpHeaders.VARY).contains("Accept-Encoding"));
    }

    @Test
    void testAGzippedAssetKeepsItsEtag() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.js", "gzip"), response, (req, res) -> {
            final HttpServletResponse http = (HttpServletResponse) res;
            http.setContentType("text/javascript");
            http.setHeader(HttpHeaders.ETAG, "W/\"711418-1\"");
            http.getOutputStream().write(SCRIPT);
        });

        // 3.Assert
        assertEquals("gzip", response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertEquals("W/\"711418-1\"", response.getHeader(HttpHeaders.ETAG));
    }

    @Test
    void testWebpIsNotGzipped() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final byte[] image = new byte[512];

        // 2.Act
        filter.doFilter(get("/public/hero.webp", "gzip"), response, write("image/webp", image));

        // 3.Assert
        assertNull(response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(image, response.getContentAsByteArray());
        assertNull(response.getHeader(HttpHeaders.VARY));
    }

    @Test
    void testARangeRequestIsNotGzipped() throws Exception {
        // 1.Arrange
        final MockHttpServletRequest request = get("/public/index.js", "gzip");
        request.addHeader(HttpHeaders.RANGE, "bytes=0-10");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(request, response, write("text/javascript", SCRIPT));

        // 3.Assert
        assertNull(response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(SCRIPT, response.getContentAsByteArray());
    }

    @Test
    void testANotModifiedAssetIsNotGzipped() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.js", "gzip"), response, (req, res) -> {
            final HttpServletResponse http = (HttpServletResponse) res;
            http.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
            http.setContentType("text/javascript");
        });

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
        assertNull(response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertEquals(0, response.getContentAsByteArray().length);
    }

    @Test
    void testApiJsonIsLeftAlone() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final byte[] json = ("{\"ok\":true,\"pad\":\"" + "x".repeat(400) + "\"}").getBytes(StandardCharsets.UTF_8);

        // 2.Act
        filter.doFilter(get("/api/cars", "gzip"), response, write("application/vnd.paw.car.summary.list.v1+json", json));

        // 3.Assert
        assertNull(response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(json, response.getContentAsByteArray());
    }

    @Test
    void testAnAlreadyEncodedBodyIsNotGzippedAgain() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/index.js", "gzip"), response, (req, res) -> {
            final HttpServletResponse http = (HttpServletResponse) res;
            http.setContentType("text/javascript");
            http.setHeader(HttpHeaders.CONTENT_ENCODING, "gzip");
            http.getOutputStream().write(SCRIPT);
        });

        // 3.Assert
        assertEquals("gzip", response.getHeader(HttpHeaders.CONTENT_ENCODING));
        assertArrayEquals(SCRIPT, response.getContentAsByteArray());
    }

    @Test
    void testAMissingAssetIsNotGzipped() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        filter.doFilter(get("/public/missing.js", "gzip"), response, (req, res) ->
                ((HttpServletResponse) res).sendError(404));

        // 3.Assert
        assertEquals(404, response.getStatus());
        assertNull(response.getHeader(HttpHeaders.CONTENT_ENCODING));
    }

    @Test
    void testAcceptsGzipReadsQualityAndStar() {
        // 1.Arrange — encodings a browser or a probe may send

        // 2.Act / 3.Assert
        assertTrue(GzipFilter.acceptsGzip("gzip"));
        assertTrue(GzipFilter.acceptsGzip("deflate, gzip;q=0.8"));
        assertTrue(GzipFilter.acceptsGzip("*"));
        assertFalse(GzipFilter.acceptsGzip("gzip;q=0"));
        assertFalse(GzipFilter.acceptsGzip("br"));
        assertFalse(GzipFilter.acceptsGzip(null));
    }

    private static FilterChain write(final String contentType, final byte[] body) {
        return (req, res) -> {
            final HttpServletResponse http = (HttpServletResponse) res;
            http.setContentType(contentType);
            http.setContentLength(body.length);
            http.getOutputStream().write(body);
        };
    }

    private static MockHttpServletRequest get(final String path, final String acceptEncoding) {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/paw-2026a-08" + path);
        request.setContextPath("/paw-2026a-08");
        if (acceptEncoding != null) {
            request.addHeader(HttpHeaders.ACCEPT_ENCODING, acceptEncoding);
        }
        return request;
    }

    private static byte[] gunzip(final byte[] body) throws Exception {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(body))) {
            return in.readAllBytes();
        }
    }
}
