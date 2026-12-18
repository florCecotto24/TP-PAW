package ar.edu.itba.paw.webapp.security.auth;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class PendingCatalogRequestMatcherTest {

    private final PendingCatalogRequestMatcher matcher = new PendingCatalogRequestMatcher();

    private static MockHttpServletRequest get(final String path, final String validated) {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        if (validated != null) {
            request.setParameter("validated", validated);
        }
        return request;
    }

    @Test
    void testMatchesThePendingModelsQueue() {
        // 1. Arrange
        final MockHttpServletRequest request = get("/api/models", "false");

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

    @Test
    void testMatchesAnyValueJerseyReadsAsFalse() {
        // 1. Arrange — Jersey parses every value other than "true" as false
        final MockHttpServletRequest request = get("/api/models", "no");

        // 2. Act
        final boolean matches = matcher.matches(request);

        // 3. Assert
        Assertions.assertTrue(matches);
    }

    @Test
    void testDoesNotMatchThePublicValidatedCatalog() {
        // 1. Arrange
        final MockHttpServletRequest request = get("/api/models", "TRUE");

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
