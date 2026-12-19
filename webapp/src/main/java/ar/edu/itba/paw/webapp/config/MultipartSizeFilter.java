package ar.edu.itba.paw.webapp.config;

import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerRequestFilter;
import javax.ws.rs.container.ResourceInfo;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.ext.Provider;

import org.springframework.beans.factory.annotation.Autowired;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.exception.PayloadTooLargeException;
import ar.edu.itba.paw.webapp.support.BoundedRequestStream;
import ar.edu.itba.paw.webapp.support.MultipartUpload;
import ar.edu.itba.paw.webapp.support.UploadLimits;

@Provider
public final class MultipartSizeFilter implements ContainerRequestFilter {

    @Context
    private ResourceInfo resourceInfo;

    @Autowired
    private UploadLimits uploadLimits;

    @Override
    public void filter(final ContainerRequestContext requestContext) {
        if (!isMultipart(requestContext.getMediaType())) {
            return;
        }
        final long maxBytes = uploadLimits.multipartMaxBytes(uploadKind());
        if (contentLength(requestContext) > maxBytes) {
            throw new PayloadTooLargeException(MessageKeys.ERROR_PAYLOAD_TOO_LARGE);
        }
        requestContext.setEntityStream(new BoundedRequestStream(requestContext.getEntityStream(), maxBytes));
    }

    private MultipartUpload.Kind uploadKind() {
        final MultipartUpload upload = resourceInfo.getResourceMethod().getAnnotation(MultipartUpload.class);
        return upload == null ? MultipartUpload.Kind.CAR_PUBLISH : upload.value();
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
