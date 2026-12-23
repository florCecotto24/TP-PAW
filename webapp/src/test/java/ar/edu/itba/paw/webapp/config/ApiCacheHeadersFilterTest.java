package ar.edu.itba.paw.webapp.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerResponseContext;
import javax.ws.rs.core.CacheControl;
import javax.ws.rs.core.EntityTag;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.MultivaluedHashMap;
import javax.ws.rs.core.MultivaluedMap;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Variant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.security.jwt.TokenService;
import ar.edu.itba.paw.webapp.support.CacheableBinaryResponses;
import ar.edu.itba.paw.webapp.support.ConditionalJsonResponses;

@ExtendWith(MockitoExtension.class)
class ApiCacheHeadersFilterTest {

    private final ApiCacheHeadersFilter filter = new ApiCacheHeadersFilter();

    @Mock
    private ContainerRequestContext requestContext;

    @Mock
    private ContainerResponseContext responseContext;

    private MultivaluedMap<String, Object> headers;

    @BeforeEach
    void setUp() {
        headers = new MultivaluedHashMap<>();
        when(responseContext.getHeaders()).thenAnswer(invocation -> headers);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void givenGet() {
        when(requestContext.getMethod()).thenReturn("GET");
    }

    private void givenJsonGet() {
        givenGet();
        when(responseContext.getMediaType()).thenReturn(MediaType.valueOf(VndMediaType.CAR_SUMMARY_V1_JSON));
    }

    private static void authenticateAnonymous() {
        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken(
                        "anon", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
    }

    private static void authenticateUser() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken("user@example.com", "secret", "ROLE_USER"));
    }

    private void sendBearer() {
        when(requestContext.getHeaderString(HttpHeaders.AUTHORIZATION)).thenReturn("Bearer access-token");
    }

    private void markTokensIssued() {
        when(requestContext.getProperty(TokenService.TOKENS_ISSUED_ATTRIBUTE)).thenReturn(Boolean.TRUE);
    }

    private static Request requestWithoutMatchingEtag(final String etagValue) {
        final Request request = mock(Request.class);
        when(request.evaluatePreconditions(new EntityTag(etagValue))).thenReturn(null);
        return request;
    }

    @Test
    void testAnonymousJsonGetUsesNoStoreAndVariesOnAcceptAndAuthorization() {
        // 1.Arrange
        givenJsonGet();
        authenticateAnonymous();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("no-store", headers.getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("Accept, Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testAuthenticatedJsonGetUsesPrivateNoCache() {
        // 1.Arrange
        givenJsonGet();
        authenticateUser();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("private, no-cache", headers.getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("Accept, Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testAHeadGetsThePolicyOfItsGet() {
        // 1.Arrange
        when(requestContext.getMethod()).thenReturn("HEAD");
        when(responseContext.getMediaType()).thenReturn(MediaType.valueOf(VndMediaType.CAR_SUMMARY_V1_JSON));
        authenticateUser();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("private, no-cache", headers.getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("Accept, Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testAuthorizationHeaderAloneMakesJsonGetPrivate() {
        // 1.Arrange — a Bearer the filter chain did not accept still makes the response caller-specific
        givenJsonGet();
        authenticateAnonymous();
        sendBearer();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("private, no-cache", headers.getFirst(HttpHeaders.CACHE_CONTROL));
    }

    @Test
    void testConditionalJsonForAuthenticatedCallerBecomesPrivate() {
        // 1.Arrange — GET /cars/{id} sets its own policy and ETag
        givenGet();
        authenticateUser();
        sendBearer();
        final Response response = ConditionalJsonResponses.okOrNotModified(
                requestWithoutMatchingEtag("car-7-private-1"), "car-7-private-1", VndMediaType.CAR_PRIVATE_V1_JSON, () -> "{}");
        headers = response.getMetadata();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        final CacheControl cacheControl = (CacheControl) headers.getFirst(HttpHeaders.CACHE_CONTROL);
        assertTrue(cacheControl.isPrivate());
        assertTrue(cacheControl.isNoCache());
        assertEquals("Accept, Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testConditionalJsonForAnonymousCallerStaysSharedButVariesOnAuthorization() {
        // 1.Arrange
        givenGet();
        authenticateAnonymous();
        final Response response = ConditionalJsonResponses.okOrNotModified(
                requestWithoutMatchingEtag("car-7-detail-1"), "car-7-detail-1", VndMediaType.CAR_V1_JSON, () -> "{}");
        headers = response.getMetadata();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        final CacheControl cacheControl = (CacheControl) headers.getFirst(HttpHeaders.CACHE_CONTROL);
        assertFalse(cacheControl.isPrivate());
        assertEquals("Accept, Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testBinaryForAuthenticatedCallerBecomesPrivate() {
        // 1.Arrange — car pictures and profile pictures share CacheableBinaryResponses.of
        givenGet();
        authenticateUser();
        sendBearer();
        final BinaryContent content = new BinaryContent(new byte[] {1, 2, 3}, "image/png", "car.png");
        final String sha256;
        try {
            sha256 = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.getBytes()));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        final Request request = requestWithoutMatchingEtag(sha256);
        final List<Variant> variants = Variant.mediaTypes(MediaType.valueOf("image/png")).build();
        when(request.selectVariant(variants)).thenReturn(variants.get(0));
        headers = CacheableBinaryResponses.of(request, content).getMetadata();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertTrue(((CacheControl) headers.getFirst(HttpHeaders.CACHE_CONTROL)).isPrivate());
        assertEquals("Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testStringPolicyForAuthenticatedCallerGetsPrivatePrepended() {
        // 1.Arrange
        givenGet();
        authenticateUser();
        headers.putSingle(HttpHeaders.CACHE_CONTROL, "no-cache, must-revalidate");

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("private, no-cache, must-revalidate", headers.getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testStringPolicyForAnonymousCallerIsKept() {
        // 1.Arrange
        givenGet();
        authenticateAnonymous();
        headers.putSingle(HttpHeaders.CACHE_CONTROL, "no-cache, must-revalidate");

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("no-cache, must-revalidate", headers.getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testIssuedTokensForceNoStoreOverTheResourcePolicy() {
        // 1.Arrange — Bearer <refresh> on GET /cars/{id}: the 200 carries a new token pair
        givenGet();
        authenticateUser();
        markTokensIssued();
        final Response response = ConditionalJsonResponses.okOrNotModified(
                requestWithoutMatchingEtag("car-7-detail-1"), "car-7-detail-1", VndMediaType.CAR_V1_JSON, () -> "{}");
        headers = response.getMetadata();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("private, no-store", headers.getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("Accept, Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testIssuedTokensForceNoStoreOnDefaultJsonGet() {
        // 1.Arrange — Basic login against GET /api/
        givenJsonGet();
        authenticateUser();
        markTokensIssued();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("private, no-store", headers.getFirst(HttpHeaders.CACHE_CONTROL));
    }

    @Test
    void testIssuedTokensForceNoStoreOnNonGet() {
        // 1.Arrange
        when(requestContext.getMethod()).thenReturn("POST");
        authenticateUser();
        markTokensIssued();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("private, no-store", headers.getFirst(HttpHeaders.CACHE_CONTROL));
    }

    @Test
    void testNonGetWithoutPolicyIsLeftToSpringSecurityDefaults() {
        // 1.Arrange
        when(requestContext.getMethod()).thenReturn("POST");
        authenticateUser();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertNull(headers.getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testNonJsonGetWithoutPolicyGetsNoDefault() {
        // 1.Arrange
        givenGet();
        when(responseContext.getMediaType()).thenReturn(MediaType.APPLICATION_OCTET_STREAM_TYPE);
        authenticateAnonymous();

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertNull(headers.getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("Authorization", headers.getFirst(HttpHeaders.VARY));
    }

    @Test
    void testAppendsToExistingVaryWithoutDuplicatesOrPrefixMatches() {
        // 1.Arrange — "Accept-Language" must not count as "Accept"
        givenJsonGet();
        authenticateAnonymous();
        headers.putSingle(HttpHeaders.VARY, "Accept-Language, authorization");

        // 2.Act
        filter.filter(requestContext, responseContext);

        // 3.Assert
        assertEquals("Accept-Language, authorization, Accept", headers.getFirst(HttpHeaders.VARY));
    }
}
