package ar.edu.itba.paw.webapp.controller.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * {@code PATCH /users/{id}} with a session, through the real filters down to an in-memory database: the
 * password change and the profile and admin fields of one body are applied together or not at all.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserPatchHttpTest {

    private static final String USER = "user@example.com";
    private static final String STRANGER = "stranger@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String NEW_PASSWORD = "brand-new-pass-34";
    private static final String CBU = "2850590940090418135201";
    private static final String OTHER_CBU = "0000003100010000000001";
    private static final String PASSWORD_CHANGE = "\"currentPassword\": \"" + PASSWORD + "\", \"password\": \""
            + NEW_PASSWORD + "\", \"passwordConfirm\": \"" + NEW_PASSWORD + "\"";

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
    private Runnable beforeTheBodyIsRead = () -> { };

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(USER, "USER");
        insertAccount(STRANGER, "USER");
        insertAccount(ADMIN, "ADMIN");
        final Filter slowBodyFilterChain = (request, response, chain) -> springSecurityFilterChain.doFilter(
                request, response, (securedRequest, securedResponse) -> {
                    beforeTheBodyIsRead.run();
                    chain.doFilter(securedRequest, securedResponse);
                });
        api = new ApiHttpClient(applicationContext, slowBodyFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "users");
    }

    @Test
    void testAProfileFieldTheServiceRejectsKeepsTheOldPassword() throws Exception {
        // 1.Arrange — a birth date in the future passes the form and fails in the service

        // 2.Act
        final MockHttpServletResponse response =
                patch(USER, "{" + PASSWORD_CHANGE + ", \"birthDate\": \"2999-01-01\"}", USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(passwordMatches(USER, PASSWORD));
    }

    @Test
    void testTheUserChangesThePasswordAndAProfileFieldTogether() throws Exception {
        // 1.Arrange — the user of setUp

        // 2.Act
        final MockHttpServletResponse response =
                patch(USER, "{" + PASSWORD_CHANGE + ", \"about\": \"Hello\"}", USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(passwordMatches(USER, NEW_PASSWORD));
        assertEquals("Hello", userColumn(USER, "about"));
    }

    @Test
    void testAnAdminFieldFromAUserKeepsThePasswordAndTheProfile() throws Exception {
        // 1.Arrange — an ordinary user asks for the admin role

        // 2.Act
        final MockHttpServletResponse response =
                patch(USER, "{" + PASSWORD_CHANGE + ", \"about\": \"Hello\", \"role\": \"admin\"}", USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertTrue(passwordMatches(USER, PASSWORD));
        assertNull(userColumn(USER, "about"));
        assertEquals("USER", userColumn(USER, "user_role"));
    }

    @Test
    void testAnAdminCannotChangeAnotherUsersPassword() throws Exception {
        // 1.Arrange — the admin knows the user's current password

        // 2.Act
        final MockHttpServletResponse response =
                patch(USER, "{" + PASSWORD_CHANGE + ", \"about\": \"Hello\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertTrue(passwordMatches(USER, PASSWORD));
        assertNull(userColumn(USER, "about"));
    }

    @Test
    void testAnAdminEditsAnotherUsersProfile() throws Exception {
        // 1.Arrange — the user of setUp

        // 2.Act
        final MockHttpServletResponse response = patch(USER, "{\"about\": \"Moderated\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("Moderated", userColumn(USER, "about"));
    }

    @ParameterizedTest
    @ValueSource(strings = {OTHER_CBU, ""})
    void testAnAdminNeitherChangesNorClearsAnotherUsersCbu(final String cbu) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE users SET cbu = ? WHERE email = ?", CBU, USER);

        // 2.Act
        final MockHttpServletResponse response =
                patch(USER, "{\"about\": \"Moderated\", \"cbu\": \"" + cbu + "\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(CBU, userColumn(USER, "cbu"));
        assertNull(userColumn(USER, "about"));
    }

    @ParameterizedTest
    @ValueSource(strings = {USER, ADMIN})
    void testEveryoneChangesTheirOwnCbu(final String user) throws Exception {
        // 1.Arrange — the accounts of setUp have no CBU

        // 2.Act
        final MockHttpServletResponse response = patch(user, "{\"cbu\": \"" + CBU + "\"}", user);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(CBU, userColumn(user, "cbu"));
    }

    @Test
    void testAConstraintValidatorWithSpringDependenciesRejectsAnInvalidPhone() throws Exception {
        // 1.Arrange — the user of setUp

        // 2.Act
        final MockHttpServletResponse response = patch(USER, "{\"phoneNumber\": \"not-a-phone\"}", USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"phoneNumber\""));
        assertNull(userColumn(USER, "phone_number"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "currentPassword|es|Este campo sólo se usa junto con una contraseña nueva.",
        "currentPassword|en|This field is only used together with a new password.",
        "passwordConfirm|es|Este campo sólo se usa junto con una contraseña nueva.",
        "passwordConfirm|en|This field is only used together with a new password."
    })
    void testAPasswordCompanionWithoutThePasswordIsRejectedOnItsField(
            final String field, final String language, final String message) throws Exception {
        // 1.Arrange
        final String body = "{\"about\": \"Hello\", \"" + field + "\": \"" + PASSWORD + "\"}";

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/users/" + userColumn(USER, "id"), VndMediaType.USER_PRIVATE_V1_JSON, body,
                VndMediaType.USER_PRIVATE_V1_JSON, ApiHttpClient.basic(USER, PASSWORD),
                request -> request.addHeader("Accept-Language", language));

        // 3.Assert
        final String answer = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(answer.contains("\"field\":\"" + field + "\""), answer);
        assertTrue(answer.contains(message), answer);
        assertNull(userColumn(USER, "about"));
    }

    @Test
    void testAStrangerCannotEditAProfile() throws Exception {
        // 1.Arrange — the user of setUp

        // 2.Act
        final MockHttpServletResponse response = patch(USER, "{\"about\": \"Mine now\"}", STRANGER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertNull(userColumn(USER, "about"));
    }

    @Test
    void testAStrangerCannotChangeAPassword() throws Exception {
        // 1.Arrange — the stranger knows the user's current password

        // 2.Act
        final MockHttpServletResponse response = patch(USER, "{" + PASSWORD_CHANGE + "}", STRANGER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertTrue(passwordMatches(USER, PASSWORD));
    }

    @Test
    void testAnAdminDemotedBeforeTheBodyArrivesPromotesNobody() throws Exception {
        // 1.Arrange
        beforeTheBodyIsRead = () ->
                jdbcTemplate.update("UPDATE users SET user_role = 'USER' WHERE email = ?", ADMIN);

        // 2.Act
        final MockHttpServletResponse response = patch(USER, "{\"role\": \"admin\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals("USER", userColumn(USER, "user_role"));
    }

    @Test
    void testAnAdminWhosePasswordWasResetBeforeTheBodyArrivesPromotesNobody() throws Exception {
        // 1.Arrange
        beforeTheBodyIsRead = () -> bumpPasswordVersion(ADMIN);

        // 2.Act
        final MockHttpServletResponse response = patch(USER, "{\"role\": \"admin\"}", ADMIN);

        // 3.Assert
        assertRevokedSession(response);
        assertEquals("USER", userColumn(USER, "user_role"));
    }

    @Test
    void testASessionRevokedBeforeTheBodyArrivesEditsNothing() throws Exception {
        // 1.Arrange
        final String accessToken = api.get("/config", VndMediaType.CLIENT_CONFIG_V1_JSON,
                ApiHttpClient.basic(USER, PASSWORD)).getHeader("X-Access-Token");
        beforeTheBodyIsRead = () -> bumpPasswordVersion(USER);

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/users/" + userColumn(USER, "id"), VndMediaType.USER_PRIVATE_V1_JSON, "{\"about\": \"Stolen\"}",
                VndMediaType.USER_PRIVATE_V1_JSON, "Bearer " + accessToken);

        // 3.Assert
        assertRevokedSession(response);
        assertNull(userColumn(USER, "about"));
    }

    private static void assertRevokedSession(final MockHttpServletResponse response) throws Exception {
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals("Bearer realm=\"ryden\", error=\"invalid_token\"", response.getHeader("WWW-Authenticate"));
        assertTrue(response.getContentAsString(StandardCharsets.UTF_8).contains("\"code\":\"invalid_token\""));
    }

    private void bumpPasswordVersion(final String email) {
        jdbcTemplate.update("UPDATE users SET password_version = password_version + 1 WHERE email = ?", email);
    }

    private MockHttpServletResponse patch(final String target, final String body, final String signedInAs)
            throws Exception {
        return api.patch(
                "/users/" + userColumn(target, "id"),
                VndMediaType.USER_PRIVATE_V1_JSON,
                body,
                VndMediaType.USER_PRIVATE_V1_JSON,
                ApiHttpClient.basic(signedInAs, PASSWORD));
    }

    private boolean passwordMatches(final String email, final String password) {
        return passwordEncoder.matches(password, userColumn(email, "password_hash"));
    }

    private String userColumn(final String email, final String column) {
        return jdbcTemplate.queryForObject(
                "SELECT CAST(" + column + " AS VARCHAR(500)) FROM users WHERE email = ?", String.class, email);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
