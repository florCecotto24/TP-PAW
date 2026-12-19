package ar.edu.itba.paw.webapp.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import javax.ws.rs.DELETE;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class UnservedApiRequestMatcherTest {

    private static final String CONTEXT_PATH = "/paw-2026a-08";

    @Path("/toys")
    public static class ToyResource {

        @GET
        public String list() {
            return "toys";
        }

        @POST
        public String add(final String toy) {
            return toy;
        }

        @GET
        @Path("/{id}")
        public String one(@PathParam("id") final long id) {
            return "toy";
        }

        @DELETE
        @Path("/{id}")
        public String remove(@PathParam("id") final long id) {
            return "removed";
        }
    }

    @Path("/boxes")
    public static class BoxResource {

        @Path("/{id}")
        public ToyResource box(@PathParam("id") final long id) {
            return new ToyResource();
        }
    }

    private final UnservedApiRequestMatcher matcher =
            new UnservedApiRequestMatcher(Set.of(ToyResource.class, BoxResource.class));

    @ParameterizedTest
    @CsvSource({"GET, /api/toys", "POST, /api/toys", "GET, /api/toys/7", "DELETE, /api/toys/7"})
    void testAVerbAMethodAnswersIsServed(final String verb, final String path) {
        // 1.Arrange — the toy resources of the matcher

        // 2.Act
        final boolean unserved = matcher.matches(request(verb, path));

        // 3.Assert
        assertFalse(unserved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/toys/", "/api/toys/7/"})
    void testATrailingSlashIsServedToo(final String path) {
        // 1.Arrange — the toy resources of the matcher

        // 2.Act
        final boolean unserved = matcher.matches(request("GET", path));

        // 3.Assert
        assertFalse(unserved);
    }

    @Test
    void testAHeadIsServedWhereAGetIs() {
        // 1.Arrange — GET /toys/{id} exists, HEAD has no method of its own

        // 2.Act
        final boolean unserved = matcher.matches(request("HEAD", "/api/toys/7"));

        // 3.Assert
        assertFalse(unserved);
    }

    @ParameterizedTest
    @CsvSource({"PUT, /api/toys/7", "DELETE, /api/toys", "get, /api/toys"})
    void testAVerbNoMethodAnswersIsUnserved(final String verb, final String path) {
        // 1.Arrange — the toy resources of the matcher

        // 2.Act
        final boolean unserved = matcher.matches(request(verb, path));

        // 3.Assert
        assertTrue(unserved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/nope", "/api/toys/7/nope", "/api/toysnope"})
    void testAPathNoResourceAnswersIsUnserved(final String path) {
        // 1.Arrange — the toy resources of the matcher

        // 2.Act
        final boolean unserved = matcher.matches(request("GET", path));

        // 3.Assert
        assertTrue(unserved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api", "/api/"})
    void testTheApiRootIsUnservedWithoutAResourceOnIt(final String path) {
        // 1.Arrange — no toy resource sits on /

        // 2.Act
        final boolean unserved = matcher.matches(request("GET", path));

        // 3.Assert
        assertTrue(unserved);
    }

    @ParameterizedTest
    @CsvSource({"GET, /api/boxes/7", "DELETE, /api/boxes/7/anything/else", "PUT, /api/boxes/7/"})
    void testEverythingUnderALocatorIsServed(final String verb, final String path) {
        // 1.Arrange — /boxes/{id} hands the request to another resource only when it runs

        // 2.Act
        final boolean unserved = matcher.matches(request(verb, path));

        // 3.Assert
        assertFalse(unserved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/nope", "/apinope", "/toys/nope", "/"})
    void testAPathOutsideTheApiNeverMatches(final String path) {
        // 1.Arrange — the toy resources of the matcher

        // 2.Act
        final boolean unserved = matcher.matches(request("GET", path));

        // 3.Assert
        assertFalse(unserved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/toys;x=1", "/api/toys/7;x=1", "/api/%74oys"})
    void testAPathWithMatrixParametersOrEscapesIsNeverUnserved(final String path) {
        // 1.Arrange — the matrix parameters hide /toys and /toys/{id}, and the escape spells /toys

        // 2.Act
        final boolean unserved = matcher.matches(request("GET", path));

        // 3.Assert
        assertFalse(unserved);
    }

    @Test
    void testNoControllersFailToStart() {
        // 1.Arrange
        final Set<Class<?>> noControllers = Set.of(String.class);

        // 2.Act / 3.Assert
        assertThrows(IllegalStateException.class, () -> new UnservedApiRequestMatcher(noControllers));
    }

    private static MockHttpServletRequest request(final String verb, final String path) {
        final MockHttpServletRequest request = new MockHttpServletRequest(verb, CONTEXT_PATH + path);
        request.setContextPath(CONTEXT_PATH);
        return request;
    }
}
