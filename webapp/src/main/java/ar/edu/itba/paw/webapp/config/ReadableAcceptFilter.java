package ar.edu.itba.paw.webapp.config;

import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerRequestFilter;
import javax.ws.rs.container.PreMatching;
import javax.ws.rs.ext.Provider;

/**
 * Reads {@code Accept} before Jersey looks for the resource method. While it looks for it, a header it cannot read
 * is answered without asking the exception mappers, so the container sends its own HTML page.
 */
@Provider
@PreMatching
public final class ReadableAcceptFilter implements ContainerRequestFilter {

    @Override
    public void filter(final ContainerRequestContext requestContext) {
        requestContext.getAcceptableMediaTypes();
    }
}
