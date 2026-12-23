package ar.edu.itba.paw.webapp.config;

import java.util.Locale;
import javax.ws.rs.HttpMethod;
import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerResponseContext;
import javax.ws.rs.container.ContainerResponseFilter;
import javax.ws.rs.core.CacheControl;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.MultivaluedMap;
import javax.ws.rs.ext.Provider;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.webapp.security.jwt.TokenService;

/**
 * Cache policy for every REST API response, applied in one place instead of per endpoint.
 *
 * <ul>
 *   <li><b>Every response</b> carries {@code Vary: Authorization}: the same URI can yield a different
 *       representation (or a different status) depending on who asks, so no cache may answer a
 *       request with the response stored for another caller.</li>
 *   <li><b>Credentialed requests</b> (an {@code Authorization} header, or an authenticated caller)
 *       always get {@code private}, also when the resource set its own policy
 *       ({@link ar.edu.itba.paw.webapp.support.ConditionalJsonResponses},
 *       {@link ar.edu.itba.paw.webapp.support.CacheableBinaryResponses}): shared caches must never
 *       keep a response computed for one user.</li>
 *   <li><b>Responses that issue JWTs</b> ({@code X-Access-Token} / {@code X-Refresh-Token}, flagged by
 *       {@link TokenService#TOKENS_ISSUED_ATTRIBUTE}) get {@code private, no-store}: a stored copy
 *       would keep the tokens on disk.</li>
 *   <li><b>Vendor-JSON GETs (and their HEAD) without their own policy</b> (no {@code Cache-Control} nor {@code ETag})
 *       get a default: {@code no-store} when anonymous, {@code private, no-cache} when credentialed,
 *       plus {@code Vary: Accept} because the same URI negotiates summary vs full representations.</li>
 * </ul>
 */
@Provider
public final class ApiCacheHeadersFilter implements ContainerResponseFilter {

    private static final String AUTHORIZATION_VARY = "Authorization";
    private static final int FIRST_ERROR_STATUS = 400;

    @Override
    public void filter(
            final ContainerRequestContext requestContext, final ContainerResponseContext responseContext) {
        final MultivaluedMap<String, Object> headers = responseContext.getHeaders();
        final boolean credentialed = isCredentialed(requestContext);

        if (needsDefaultJsonPolicy(requestContext, responseContext)) {
            appendVary(headers, HttpHeaders.ACCEPT);
            headers.putSingle(HttpHeaders.CACHE_CONTROL, credentialed ? "private, no-cache" : "no-store");
        }
        appendVary(headers, AUTHORIZATION_VARY);
        if (responseContext.getStatus() >= FIRST_ERROR_STATUS) {
            // The error message is in the request's language.
            appendVary(headers, HttpHeaders.ACCEPT_LANGUAGE);
        }

        if (Boolean.TRUE.equals(requestContext.getProperty(TokenService.TOKENS_ISSUED_ATTRIBUTE))) {
            headers.putSingle(HttpHeaders.CACHE_CONTROL, "private, no-store");
        } else if (credentialed) {
            markPrivate(headers);
        }
    }

    private static boolean needsDefaultJsonPolicy(
            final ContainerRequestContext requestContext, final ContainerResponseContext responseContext) {
        return isRead(requestContext.getMethod())
                && !responseContext.getHeaders().containsKey(HttpHeaders.CACHE_CONTROL)
                && !responseContext.getHeaders().containsKey(HttpHeaders.ETAG)
                && isJsonFamily(responseContext.getMediaType());
    }

    /** {@code HEAD} answers the headers of its {@code GET}. */
    private static boolean isRead(final String method) {
        return HttpMethod.GET.equals(method) || HttpMethod.HEAD.equals(method);
    }

    private static boolean isJsonFamily(final MediaType mediaType) {
        if (mediaType == null || !"application".equalsIgnoreCase(mediaType.getType())) {
            return false;
        }
        final String subtype = mediaType.getSubtype();
        return "json".equalsIgnoreCase(subtype) || subtype.endsWith("+json");
    }

    private static boolean isCredentialed(final ContainerRequestContext requestContext) {
        final String authorization = requestContext.getHeaderString(HttpHeaders.AUTHORIZATION);
        return (authorization != null && !authorization.isBlank()) || isAuthenticated();
    }

    private static boolean isAuthenticated() {
        final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken);
    }

    /**
     * Adds {@code private} to the policy the resource set. Without one, nothing is added: Spring
     * Security's default header writer then sends {@code no-store} when the response is committed.
     */
    private static void markPrivate(final MultivaluedMap<String, Object> headers) {
        final Object existing = headers.getFirst(HttpHeaders.CACHE_CONTROL);
        if (existing == null) {
            return;
        }
        if (existing instanceof CacheControl cacheControl) {
            cacheControl.setPrivate(true);
            return;
        }
        final String value = existing.toString();
        if (!value.toLowerCase(Locale.ROOT).contains("private")) {
            headers.putSingle(HttpHeaders.CACHE_CONTROL, "private, " + value);
        }
    }

    private static void appendVary(final MultivaluedMap<String, Object> headers, final String headerName) {
        final Object existing = headers.getFirst(HttpHeaders.VARY);
        if (existing == null) {
            headers.putSingle(HttpHeaders.VARY, headerName);
            return;
        }
        final String existingValue = existing.toString();
        for (final String token : existingValue.split(",")) {
            if (token.trim().equalsIgnoreCase(headerName)) {
                return;
            }
        }
        headers.putSingle(HttpHeaders.VARY, existingValue + ", " + headerName);
    }
}
