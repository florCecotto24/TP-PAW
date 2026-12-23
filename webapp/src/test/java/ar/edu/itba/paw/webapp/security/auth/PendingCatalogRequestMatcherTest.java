package ar.edu.itba.paw.webapp.security.auth;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

class PendingCatalogRequestMatcherTest {

    private final PendingCatalogRequestMatcher matcher = new PendingCatalogRequestMatcher();

    private static MockHttpServletRequest get(final String path, final String validated) {
        return request("GET", path, validated);
    }

    private static MockHttpServletRequest request(final String method, final String path, final String validated) {
        final MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        if (validated != null) {
            request.setParameter("validated", validated);
        }
        return request;
    }

    @Test
    void testMatchesThePendingModelsQueue() {
        // 1. Arrange
        final MockHttpServletRequest request = get("/api/brands/7/models", "false");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertTrue(matches);
    }

    @Test
    void testMatchesThePendingBrandsQueue() {
        // 1. Arrange
        final MockHttpServletRequest request = get("/api/brands", "false");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertTrue(matches);
    }

    @ParameterizedTest
    @CsvSource({
        "/api/brands, true, true",
        "/api/brands/, TRUE, true",
        "/api/brands, false, false",
        "/api/brands, maybe, false",
        "/api/brands/7/models, true, false",
        "/api/cars, true, false"})
    void testMatchesTheBrandsWithPendingModels(final String path, final String value, final boolean expected) {
        // 1. Arrange
        final MockHttpServletRequest request = get(path, null);
        request.setParameter("pendingModels", value);

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertEquals(expected, matches);
    }

    @Test
    void testMatchesFalseInAnyCase() {
        // 1. Arrange — the resource reads FALSE as false
        final MockHttpServletRequest request = get("/api/brands/7/models", "FALSE");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertTrue(matches);
    }

    @Test
    void testDoesNotMatchAValueTheResourceRejects() {
        // 1. Arrange — the resource answers 400 to a text that is neither true nor false
        final MockHttpServletRequest request = get("/api/brands/7/models", "no");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertFalse(matches);
    }

    @Test
    void testMatchesTheQueueWithATrailingSlash() {
        // 1. Arrange — Jersey serves /brands/ as the same collection, which the public /api/brands/** rule allows
        final MockHttpServletRequest request = get("/api/brands/", "false");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertTrue(matches);
    }

    @Test
    void testMatchesTheQueueOnHead() {
        // 1. Arrange — Jersey answers HEAD with the GET headers, X-Total-Count included
        final MockHttpServletRequest request = request("HEAD", "/api/brands/7/models", "false");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertTrue(matches);
    }

    @Test
    void testDoesNotMatchAPendingItemPath() {
        // 1. Arrange — single items are gated by @PreAuthorize on the resource, not by this matcher
        final MockHttpServletRequest request = get("/api/brands/3/models/7", "false");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertFalse(matches);
    }

    @Test
    void testDoesNotMatchThePublicValidatedCatalog() {
        // 1. Arrange
        final MockHttpServletRequest request = get("/api/brands/7/models", "TRUE");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertFalse(matches);
    }

    @Test
    void testDoesNotMatchTheCatalogWithoutTheParam() {
        // 1. Arrange
        final MockHttpServletRequest request = get("/api/brands", null);

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertFalse(matches);
    }

    @Test
    void testDoesNotMatchOtherCollections() {
        // 1. Arrange
        final MockHttpServletRequest request = get("/api/cars", "false");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertFalse(matches);
    }
}
