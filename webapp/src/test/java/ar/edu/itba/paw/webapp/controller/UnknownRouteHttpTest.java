package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;

/** What no controller serves is a 404 or a 405 with or without a session; a private route stays a 401. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UnknownRouteHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CONTEXT_PATH = "/paw-2026a-08";
    private static final String EMAIL = "unknown-route@example.com";
    private static final String PASSWORD = "secret-pass-12";

    @Autowired
    private DataSource dataSource;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private WebApplicationContext applicationContext;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;
    @Autowired
    @Qualifier("rydenLocaleFilter")
    private Filter rydenLocaleFilter;

    private JdbcTemplate jdbcTemplate;
    private ApiHttpClient api;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                EMAIL, passwordEncoder.encode(PASSWORD));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "users");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/nope", "/reservations/1/nope", "/cars/1/nope", "/users/1/documents", "/cars/abc"})
    void testAnUnknownRouteIsNotFoundWithoutASession(final String path) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get(path, null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType().split(";")[0]);
        assertEquals("error.notFound", json(response).path("code").asText());
    }

    @Test
    void testASessionGetsTheSameNotFound() throws Exception {
        // 1.Arrange — the account of setUp

        // 2.Act
        final MockHttpServletResponse response = api.get("/nope", null, ApiHttpClient.basic(EMAIL, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals("error.notFound", json(response).path("code").asText());
    }

    @Test
    void testAnUnsupportedVerbIsMethodNotAllowedWithoutASession() throws Exception {
        // 1.Arrange — /users answers GET and POST

        // 2.Act
        final MockHttpServletResponse response = api.delete("/users", null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_METHOD_NOT_ALLOWED, response.getStatus());
        assertTrue(response.getHeader("Allow").contains("GET"), response.getHeader("Allow"));
        assertTrue(response.getHeader("Allow").contains("POST"), response.getHeader("Allow"));
    }

    @Test
    void testAPrivateRouteAsksForASessionWhateverTheId() throws Exception {
        // 1.Arrange — no reservation 999999

        // 2.Act
        final MockHttpServletResponse response =
                api.get("/reservations/999999", VndMediaType.RESERVATION_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @CsvSource({
        "GET, /reservations/, , ",
        "POST, /reservations/, text/plain, x",
        "POST, /cars/, text/plain, x",
        "POST, /reviews/, text/plain, x"
    })
    void testATrailingSlashDoesNotOpenAPrivateRoute(
            final String verb, final String path, final String contentType, final String body) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.send(verb, path, contentType, body, null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testATrailingSlashKeepsAPublicReadOpen() throws Exception {
        // 1.Arrange
        final long userId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, EMAIL);

        // 2.Act
        final MockHttpServletResponse response = api.get("/users/" + userId + "/", VndMediaType.USER_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testARejectedTokenIsUnauthorizedOnAnUnknownRoute() throws Exception {
        // 1.Arrange — a token the server never issued

        // 2.Act
        final MockHttpServletResponse response = api.get("/nope", null, "Bearer not-a-token");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals(BearerChallenge.INVALID_TOKEN, response.getHeader("WWW-Authenticate"));
    }

    @ParameterizedTest
    @CsvSource({"GET, //cars", "GET, /cars;x=1", "GET, /cars%25", "PROPFIND, /cars"})
    void testWhatTheFirewallRejectsIsABadRequest(final String verb, final String path) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.send(verb, path, null, null, null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType().split(";")[0]);
        assertEquals("error.requestRejected", json(response).path("code").asText());
    }

    @ParameterizedTest
    @MethodSource("withAndWithoutASession")
    void testTheWadlIsNotServed(final String authorization) throws Exception {
        // 1.Arrange — the account of setUp

        // 2.Act
        final MockHttpServletResponse response = api.get("/application.wadl", null, authorization);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"es|Iniciá sesión para continuar.", "en|Sign in to continue."})
    void testTheUnauthorizedBodyFollowsTheRequestLanguage(final String language, final String message)
            throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get("/reservations", VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON,
                null, request -> request.addHeader("Accept-Language", language));

        // 3.Assert
        final JsonNode error = json(response);
        assertEquals("error.unauthorized", error.path("code").asText());
        assertEquals(message, error.path("message").asText());
    }

    @Test
    void testAMissingFileOutsideTheApiIsNotFound() throws Exception {
        // 1.Arrange — the container's file servlet answers 404 to a file it does not have
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", CONTEXT_PATH + "/nope.png");
        request.setContextPath(CONTEXT_PATH);
        request.setServletPath("/nope.png");
        request.addHeader("Accept", "image/*");
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        springSecurityFilterChain.doFilter(request, response,
                (servedRequest, servedResponse) -> ((HttpServletResponse) servedResponse).sendError(
                        HttpServletResponse.SC_NOT_FOUND));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    private static Stream<String> withAndWithoutASession() {
        return Stream.of(null, ApiHttpClient.basic(EMAIL, PASSWORD));
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }
}
