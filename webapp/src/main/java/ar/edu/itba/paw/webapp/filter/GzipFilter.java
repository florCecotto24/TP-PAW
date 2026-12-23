package ar.edu.itba.paw.webapp.filter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.GZIPOutputStream;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletOutputStream;
import javax.servlet.WriteListener;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpServletResponseWrapper;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gzip for SPA text ({@code /public} JS/CSS and the HTML shell). The WAR does this itself: Jetty and
 * Tomcat leave connector compression off, and a reverse proxy in front may skip {@code text/javascript}.
 * {@code /api} is left alone. Mapped first so the wrapper is in place before the default servlet writes.
 */
public final class GzipFilter extends OncePerRequestFilter {

    private static final int MIN_COMPRESS_BYTES = 256;
    private static final String GZIP = "gzip";

    @Override
    protected boolean shouldNotFilter(final HttpServletRequest request) {
        if (!HttpMethod.GET.matches(request.getMethod())) {
            return true;
        }
        final String path = pathOf(request);
        return "/api".equals(path) || path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(final HttpServletRequest request,
                                    final HttpServletResponse response,
                                    final FilterChain filterChain) throws ServletException, IOException {
        final boolean compress = request.getHeader(HttpHeaders.RANGE) == null
                && acceptsGzip(request.getHeader(HttpHeaders.ACCEPT_ENCODING));
        final GzipResponse wrapper = new GzipResponse(response, compress);
        filterChain.doFilter(request, wrapper);
        wrapper.finish();
    }

    static boolean acceptsGzip(final String acceptEncoding) {
        if (acceptEncoding == null || acceptEncoding.isBlank()) {
            return false;
        }
        boolean gzip = false;
        boolean star = false;
        boolean gzipDisabled = false;
        for (final String raw : acceptEncoding.split(",")) {
            final String[] parts = raw.trim().split(";");
            if (parts.length == 0 || parts[0].isBlank()) {
                continue;
            }
            final String encoding = parts[0].trim().toLowerCase(Locale.ROOT);
            final double quality = qualityOf(parts);
            if (GZIP.equals(encoding) || "x-gzip".equals(encoding)) {
                gzip = quality > 0;
                gzipDisabled = quality <= 0;
            } else if ("*".equals(encoding)) {
                star = quality > 0;
            }
        }
        if (gzipDisabled) {
            return false;
        }
        return gzip || star;
    }

    static boolean isCompressible(final String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return false;
        }
        final String type = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return "text/javascript".equals(type)
                || "application/javascript".equals(type)
                || "application/x-javascript".equals(type)
                || "text/css".equals(type)
                || "text/html".equals(type)
                || "image/svg+xml".equals(type)
                || "application/json".equals(type)
                || type.endsWith("+json");
    }

    private static void addVaryIfCompressible(final HttpServletResponse response) {
        if (isCompressible(response.getContentType())) {
            addVaryAcceptEncoding(response);
        }
    }

    private static void addVaryAcceptEncoding(final HttpServletResponse response) {
        final String vary = response.getHeader(HttpHeaders.VARY);
        if (vary == null || vary.isBlank()) {
            response.setHeader(HttpHeaders.VARY, HttpHeaders.ACCEPT_ENCODING);
            return;
        }
        for (final String token : vary.split(",")) {
            if (HttpHeaders.ACCEPT_ENCODING.equalsIgnoreCase(token.trim())) {
                return;
            }
        }
        response.setHeader(HttpHeaders.VARY, vary + ", " + HttpHeaders.ACCEPT_ENCODING);
    }

    private static String gzipEtag(final String etag) {
        if (etag == null || etag.isBlank() || etag.contains("-gzip")) {
            return etag;
        }
        if (etag.endsWith("\"")) {
            return etag.substring(0, etag.length() - 1) + "-gzip\"";
        }
        return etag + "-gzip";
    }

    private static double qualityOf(final String[] parts) {
        for (int i = 1; i < parts.length; i++) {
            final String param = parts[i].trim();
            if (param.regionMatches(true, 0, "q=", 0, 2)) {
                try {
                    return Double.parseDouble(param.substring(2).trim());
                } catch (final NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 1;
    }

    private static String pathOf(final HttpServletRequest request) {
        final String contextPath = request.getContextPath() != null ? request.getContextPath() : "";
        String path = request.getRequestURI();
        if (path == null) {
            return "";
        }
        if (!contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        return path;
    }

    /**
     * Buffers the body so {@code Content-Length} can be the gzip size. Downstream {@code Content-Length}
     * is the uncompressed size and must not reach the client.
     */
    private static final class GzipResponse extends HttpServletResponseWrapper {

        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private final boolean compress;
        private ServletOutputStream stream;
        private PrintWriter writer;
        private boolean bypass;
        private Integer contentLength;

        GzipResponse(final HttpServletResponse response, final boolean compress) {
            super(response);
            this.compress = compress;
        }

        @Override
        public ServletOutputStream getOutputStream() throws IOException {
            if (writer != null) {
                throw new IllegalStateException("getWriter() already called");
            }
            if (stream == null) {
                stream = new BufferStream(buffer);
            }
            return stream;
        }

        @Override
        public PrintWriter getWriter() throws IOException {
            if (stream != null) {
                throw new IllegalStateException("getOutputStream() already called");
            }
            if (writer == null) {
                writer = new PrintWriter(new OutputStreamWriter(buffer, charset()));
            }
            return writer;
        }

        @Override
        public void setContentLength(final int length) {
            contentLength = length;
        }

        @Override
        public void setContentLengthLong(final long length) {
            contentLength = length > Integer.MAX_VALUE ? null : (int) length;
        }

        @Override
        public void setHeader(final String name, final String value) {
            if (isContentLength(name)) {
                contentLength = parseLength(value);
                return;
            }
            super.setHeader(name, value);
        }

        @Override
        public void addHeader(final String name, final String value) {
            if (isContentLength(name)) {
                contentLength = parseLength(value);
                return;
            }
            super.addHeader(name, value);
        }

        @Override
        public void sendError(final int status) throws IOException {
            bypass = true;
            super.sendError(status);
        }

        @Override
        public void sendError(final int status, final String message) throws IOException {
            bypass = true;
            super.sendError(status, message);
        }

        @Override
        public void sendRedirect(final String location) throws IOException {
            bypass = true;
            super.sendRedirect(location);
        }

        @Override
        public void reset() {
            buffer.reset();
            stream = null;
            writer = null;
            contentLength = null;
            super.reset();
        }

        @Override
        public void resetBuffer() {
            buffer.reset();
            super.resetBuffer();
        }

        @Override
        public void flushBuffer() throws IOException {
            if (writer != null) {
                writer.flush();
            }
            if (stream != null) {
                stream.flush();
            }
        }

        void finish() throws IOException {
            if (bypass) {
                return;
            }
            flushBuffer();
            final byte[] raw = buffer.toByteArray();
            final HttpServletResponse response = (HttpServletResponse) getResponse();
            if (raw.length == 0) {
                if (contentLength != null) {
                    response.setContentLength(contentLength);
                }
                addVaryIfCompressible(response);
                return;
            }
            if (compress && shouldCompress(response, raw.length)) {
                final byte[] gzipped = gzip(raw);
                if (gzipped.length < raw.length) {
                    response.setHeader(HttpHeaders.CONTENT_ENCODING, GZIP);
                    addVaryAcceptEncoding(response);
                    final String etag = response.getHeader(HttpHeaders.ETAG);
                    if (etag != null) {
                        response.setHeader(HttpHeaders.ETAG, gzipEtag(etag));
                    }
                    response.setContentLength(gzipped.length);
                    response.getOutputStream().write(gzipped);
                    return;
                }
            }
            addVaryIfCompressible(response);
            response.setContentLength(raw.length);
            response.getOutputStream().write(raw);
        }

        private boolean shouldCompress(final HttpServletResponse response, final int length) {
            if (length < MIN_COMPRESS_BYTES) {
                return false;
            }
            final int status = response.getStatus();
            if (status != HttpServletResponse.SC_OK) {
                return false;
            }
            final String encoding = response.getHeader(HttpHeaders.CONTENT_ENCODING);
            if (encoding != null && !encoding.isBlank() && !"identity".equalsIgnoreCase(encoding)) {
                return false;
            }
            return isCompressible(response.getContentType());
        }

        private Charset charset() {
            final String encoding = getCharacterEncoding();
            if (encoding == null || encoding.isBlank()) {
                return StandardCharsets.UTF_8;
            }
            return Charset.forName(encoding);
        }

        private static boolean isContentLength(final String name) {
            return HttpHeaders.CONTENT_LENGTH.equalsIgnoreCase(name);
        }

        private static Integer parseLength(final String value) {
            try {
                return Integer.valueOf(value);
            } catch (final NumberFormatException ignored) {
                return null;
            }
        }

        private static byte[] gzip(final byte[] raw) throws IOException {
            final ByteArrayOutputStream out = new ByteArrayOutputStream(raw.length);
            try (GZIPOutputStream gzip = new GZIPOutputStream(out)) {
                gzip.write(raw);
            }
            return out.toByteArray();
        }
    }

    private static final class BufferStream extends ServletOutputStream {

        private final ByteArrayOutputStream buffer;

        BufferStream(final ByteArrayOutputStream buffer) {
            this.buffer = buffer;
        }

        @Override
        public void write(final int b) {
            buffer.write(b);
        }

        @Override
        public void write(final byte[] b, final int off, final int len) {
            buffer.write(b, off, len);
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(final WriteListener writeListener) {
            // Synchronous write of a buffered SPA asset.
        }
    }
}
