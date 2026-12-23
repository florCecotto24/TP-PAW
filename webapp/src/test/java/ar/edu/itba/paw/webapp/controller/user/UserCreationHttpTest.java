package ar.edu.itba.paw.webapp.controller.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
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
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * {@code POST /users} through the real filters of {@code web.xml}: the Spring Security chain, then Jersey
 * with the Spring-proxied {@link UserController}, down to an in-memory database.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserCreationHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String USER_EMAIL = "user@example.com";
    private static final String NEW_EMAIL = "ada@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String NAMES_AND_EMAIL =
            "\"forename\": \"Ada\", \"surname\": \"Lovelace\", \"email\": \"" + NEW_EMAIL + "\"";
    private static final String PASSWORD_PAIR =
            "\"password\": \"" + PASSWORD + "\", \"passwordConfirm\": \"" + PASSWORD + "\"";
    private static final String REGISTRATION = "{" + NAMES_AND_EMAIL + ", " + PASSWORD_PAIR + "}";
    private static final String USER_ROLE_REGISTRATION =
            "{" + NAMES_AND_EMAIL + ", " + PASSWORD_PAIR + ", \"role\": \"user\"}";
    private static final String ADMIN_CREATION = "{" + NAMES_AND_EMAIL + ", \"role\": \"admin\"}";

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
        insertAccount(ADMIN_EMAIL, "ADMIN");
        insertAccount(USER_EMAIL, "USER");

        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "email_verification_codes", "password_reset_codes", "otp_attempt_windows", "users");
    }

    @ParameterizedTest
    @ValueSource(strings = {REGISTRATION, USER_ROLE_REGISTRATION})
    void testAnonymousRegistrationCreatesAnUnverifiedUser(final String body) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = post(body, null, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals(1, accounts("user_role = 'USER' AND email_validated = FALSE"));
    }

    @Test
    void testRegistrationStoresTheLanguageOfTheRequest() throws Exception {
        // 1.Arrange — no session, an English client

        // 2.Act
        api.post("/users", VndMediaType.USER_CREATE_V1_JSON, REGISTRATION, VndMediaType.USER_V1_JSON, null,
                request -> request.addHeader("Accept-Language", "en"));

        // 3.Assert
        assertEquals(1, accounts("latest_locale = 'en'"));
    }

    @Test
    void testRegistrationIssuesAVerificationCode() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        post(REGISTRATION, null, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "email_verification_codes"));
    }

    @Test
    void testRegistrationByAnAdminCreatesAnOrdinaryUser() throws Exception {
        // 1.Arrange — the admin of setUp

        // 2.Act
        final MockHttpServletResponse response = post(REGISTRATION, ADMIN_EMAIL, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals(1, accounts("user_role = 'USER' AND email_validated = FALSE"));
    }

    @Test
    void testRegistrationAcceptingBothUserTypesAnswersThePublicUser() throws Exception {
        // 1.Arrange
        final String accept = VndMediaType.USER_PRIVATE_V1_JSON + ", " + VndMediaType.USER_V1_JSON;

        // 2.Act
        final MockHttpServletResponse response = post(REGISTRATION, null, accept);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertTrue(response.getContentType().startsWith(VndMediaType.USER_V1_JSON));
    }

    @Test
    void testRegistrationAcceptingOnlyThePrivateUserCreatesNothing() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = post(REGISTRATION, null, VndMediaType.USER_PRIVATE_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
        assertEquals(0, accounts("TRUE"));
    }

    @Test
    void testAdminCreatesAVerifiedAdmin() throws Exception {
        // 1.Arrange
        final Long adminId = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ?", Long.class, ADMIN_EMAIL);

        // 2.Act
        final MockHttpServletResponse response = post(ADMIN_CREATION, ADMIN_EMAIL, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals(1, accounts(
                "user_role = 'ADMIN' AND email_validated = TRUE AND role_assigned_by = " + adminId));
    }

    @Test
    void testAdminCreationIssuesAPasswordCode() throws Exception {
        // 1.Arrange — the admin of setUp

        // 2.Act
        post(ADMIN_CREATION, ADMIN_EMAIL, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "password_reset_codes"));
    }

    @Test
    void testAdminCreationAnswersThePublicUser() throws Exception {
        // 1.Arrange — the admin of setUp

        // 2.Act
        final MockHttpServletResponse response = post(ADMIN_CREATION, ADMIN_EMAIL, VndMediaType.USER_V1_JSON);

        // 3.Assert
        final JsonNode user = json(response);
        assertEquals(response.getHeader("Location"), user.path("links").path("self").asText());
        assertTrue(user.path("email").isMissingNode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin", "ADMIN", " Admin "})
    void testAnonymousAdminCreationIsUnauthorizedAndCreatesNothing(final String role) throws Exception {
        // 1.Arrange
        final String body = "{" + NAMES_AND_EMAIL + ", \"role\": \"" + role + "\"}";

        // 2.Act
        final MockHttpServletResponse response = post(body, null, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals(0, accounts("TRUE"));
    }

    @Test
    void testAdminCreationByAnOrdinaryUserIsForbiddenAndCreatesNothing() throws Exception {
        // 1.Arrange — the ordinary user of setUp

        // 2.Act
        final MockHttpServletResponse response = post(ADMIN_CREATION, USER_EMAIL, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(0, accounts("TRUE"));
    }

    @Test
    void testAdminCreationByADemotedAdminWithALiveTokenIsForbiddenAndCreatesNothing() throws Exception {
        // 1.Arrange
        final String accessToken = api.get(
                        "/config", VndMediaType.CLIENT_CONFIG_V1_JSON, ApiHttpClient.basic(ADMIN_EMAIL, PASSWORD))
                .getHeader("X-Access-Token");
        jdbcTemplate.update("UPDATE users SET user_role = 'USER' WHERE email = ?", ADMIN_EMAIL);

        // 2.Act
        final MockHttpServletResponse response =
                postAuthorized(ADMIN_CREATION, "Bearer " + accessToken, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(0, accounts("TRUE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"password", "passwordConfirm"})
    void testAdminCreationWithAPasswordIsRejectedOnThatField(final String field) throws Exception {
        // 1.Arrange
        final String body =
                "{" + NAMES_AND_EMAIL + ", \"role\": \"admin\", \"" + field + "\": \"" + PASSWORD + "\"}";

        // 2.Act
        final MockHttpServletResponse response = post(body, ADMIN_EMAIL, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertRejectedOn(field, response);
    }

    @Test
    void testRegistrationWithoutAPasswordIsRejectedOnThatField() throws Exception {
        // 1.Arrange
        final String body = "{" + NAMES_AND_EMAIL + ", \"passwordConfirm\": \"" + PASSWORD + "\"}";

        // 2.Act
        final MockHttpServletResponse response = post(body, null, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertRejectedOn("password", response);
    }

    @Test
    void testAnUnknownRoleIsRejectedOnThatField() throws Exception {
        // 1.Arrange
        final String body = "{" + NAMES_AND_EMAIL + ", " + PASSWORD_PAIR + ", \"role\": \"owner\"}";

        // 2.Act
        final MockHttpServletResponse response = post(body, null, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertRejectedOn("role", response);
    }

    @Test
    void testAdminCreationWithATakenEmailIsAConflict() throws Exception {
        // 1.Arrange
        final String body = ADMIN_CREATION.replace(NEW_EMAIL, USER_EMAIL);

        // 2.Act
        final MockHttpServletResponse response = post(body, ADMIN_EMAIL, VndMediaType.USER_V1_JSON);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
    }

    private void assertRejectedOn(final String field, final MockHttpServletResponse response) throws Exception {
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        final JsonNode errors = json(response).path("errors");
        assertEquals(1, errors.size(), errors::toString);
        assertEquals(field, errors.path(0).path("field").asText());
        assertEquals(0, accounts("TRUE"));
    }

    private MockHttpServletResponse post(final String body, final String signedInAs, final String accept)
            throws Exception {
        return postAuthorized(
                body, signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD), accept);
    }

    private MockHttpServletResponse postAuthorized(
            final String body, final String authorization, final String accept) throws Exception {
        return api.post("/users", VndMediaType.USER_CREATE_V1_JSON, body, accept, authorization);
    }

    /** How many accounts with the email of the request body match {@code condition}. */
    private int accounts(final String condition) {
        return JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "users", "email = '" + NEW_EMAIL + "' AND " + condition);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
