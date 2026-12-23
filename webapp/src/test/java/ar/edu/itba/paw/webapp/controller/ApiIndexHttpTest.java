package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/** {@code GET /api/}: the entry point is public and links to every top-level collection. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ApiIndexHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private WebApplicationContext applicationContext;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;
    @Autowired
    @Qualifier("rydenLocaleFilter")
    private Filter rydenLocaleFilter;

    private ApiHttpClient api;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
    }

    @Test
    void testAnonymousGetsTheIndexInItsVendorMediaType() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get("/", VndMediaType.API_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.API_V1_JSON, response.getContentType().split(";")[0]);
    }

    @Test
    void testTheIndexLinksToItselfAndToEveryCollection() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode links = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("links");

        // 3.Assert
        assertTrue(links.path("self").asText().endsWith("/api/"), links::toString);
        for (final String rel : new String[] {"config", "users", "cars", "reservations", "reviews", "brands",
                "models", "neighborhoods"}) {
            assertTrue(links.path(rel).asText().endsWith("/api/" + rel), rel);
        }
    }

    @Test
    void testTheIndexDescribesTheQueryParametersOfTheUsersCollection() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode users = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources").path("users");

        // 3.Assert
        assertTrue(users.path("href").asText().endsWith("/api/users"));
        assertTrue(users.path("itemTemplate").asText().endsWith("/api/users/{id}"), users::toString);
        assertTrue(users.path("queryParams").toString().contains("\"email\""), users::toString);
    }

    @ParameterizedTest
    @ValueSource(strings = {"users", "cars", "reservations", "reviews", "brands", "models", "neighborhoods"})
    void testEveryCollectionAnnouncesTheTemplateOfItsItems(final String collection) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode resource =
                json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources").path(collection);

        // 3.Assert
        assertTrue(resource.path("itemTemplate").asText().endsWith("/api/" + collection + "/{id}"),
                resource::toString);
    }

    @ParameterizedTest
    @ValueSource(strings = {"users", "cars", "reservations", "reviews", "brands", "models", "neighborhoods"})
    void testEveryCollectionAnnouncesItsPaging(final String collection) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode queryParams = json(api.get("/", VndMediaType.API_V1_JSON, null))
                .path("resources").path(collection).path("queryParams");

        // 3.Assert
        assertTrue(queryParams.toString().contains("\"page\",\"pageSize\""), queryParams::toString);
    }

    @Test
    void testTheIndexAnnouncesNoResourceThatNoControllerServes() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode resources = json(api.get("/", VndMediaType.API_V1_JSON, null)).path("resources");

        // 3.Assert
        assertTrue(resources.path("image").isMissingNode(), resources::toString);
    }

    @Test
    void testAWildcardAcceptGetsTheIndexToo() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get("/", "*/*", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testAnotherMediaTypeIsNotAcceptable() throws Exception {
        // 1.Arrange — the index only has one representation

        // 2.Act
        final MockHttpServletResponse response = api.get("/", VndMediaType.USER_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @Test
    void testTheIndexIsNotAnswerToAWrite() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response =
                api.post("/", VndMediaType.API_V1_JSON, "{}", VndMediaType.API_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_METHOD_NOT_ALLOWED, response.getStatus());
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
