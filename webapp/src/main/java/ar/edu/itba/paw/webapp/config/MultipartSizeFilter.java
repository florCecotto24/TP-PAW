package ar.edu.itba.paw.webapp.config;

import java.lang.reflect.Method;

import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerRequestFilter;
import javax.ws.rs.container.DynamicFeature;
import javax.ws.rs.container.ResourceInfo;
import javax.ws.rs.core.FeatureContext;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.ext.Provider;

import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.exception.PayloadTooLargeException;
import ar.edu.itba.paw.webapp.support.BoundedRequestStream;
import ar.edu.itba.paw.webapp.support.MultipartUpload;
import ar.edu.itba.paw.webapp.support.UploadLimitResolver;

/**
 * Registers a bounded multipart size filter per JAX-RS resource method using the limit declared
 * by {@link MultipartUpload} (or {@link MultipartUpload.Kind#CAR_PUBLISH} by default).
 */
@Provider
public final class MultipartSizeFilter implements DynamicFeature {

    private final UploadLimitResolver uploadLimitResolver;

    @Autowired
    public MultipartSizeFilter(final UploadLimitResolver uploadLimitResolver) {
        this.uploadLimitResolver = uploadLimitResolver;
    }

    @Override
    public void configure(final ResourceInfo resourceInfo, final FeatureContext context) {
        final Method method = resourceInfo.getResourceMethod();
        final MultipartUpload upload = method == null ? null : method.getAnnotation(MultipartUpload.class);
        final MultipartUpload.Kind kind = upload == null ? MultipartUpload.Kind.CAR_PUBLISH : upload.value();
        context.register(new BoundMultipartSizeFilter(uploadLimitResolver.multipartMaxBytes(kind)));
    }

    private static final class BoundMultipartSizeFilter implements ContainerRequestFilter {

        private final long maxBytes;

        private BoundMultipartSizeFilter(final long maxBytes) {
            this.maxBytes = maxBytes;
        }

        @Override
        public void filter(final ContainerRequestContext requestContext) {
            if (!isMultipart(requestContext.getMediaType())) {
                return;
            }
            if (contentLength(requestContext) > maxBytes) {
                throw new PayloadTooLargeException(MessageKeys.ERROR_PAYLOAD_TOO_LARGE);
            }
            requestContext.setEntityStream(new BoundedRequestStream(requestContext.getEntityStream(), maxBytes));
        }
    }

    private static boolean isMultipart(final MediaType mediaType) {
        return mediaType != null && "multipart".equalsIgnoreCase(mediaType.getType());
    }

    // Not getLength(): it is an int, and Jersey fails on a Content-Length over 2 GiB.
    private static long contentLength(final ContainerRequestContext requestContext) {
        final String header = requestContext.getHeaderString(HttpHeaders.CONTENT_LENGTH);
        try {
            return header == null ? -1 : Long.parseLong(header.trim());
        } catch (final NumberFormatException e) {
            return -1;
        }
    }
}
