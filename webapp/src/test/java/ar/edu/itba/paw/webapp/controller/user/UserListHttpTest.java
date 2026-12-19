package ar.edu.itba.paw.webapp.controller.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;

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
 * {@code GET /users}: anyone may look an account up by email, only an admin may read the roster, through the
 * real filters down to an in-memory database.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserListHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String ADMIN = "admin@example.com";
    private static final String ANA = "ana@example.com";
    private static final String BEN = "ben@example.com";
    private static final String GONE = "gone@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PHONE = "1155550000";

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
        insertAccount(ADMIN, "Root", "ADMIN");
        insertAccount(ANA, "Ana", "USER");
        insertAccount(BEN, "Ben", "USER");
        insertAccount(GONE, "Gone", "USER");
        jdbcTemplate.update("UPDATE users SET deleted_at = ? WHERE email = ?",
                LocalDate.of(2026, 5, 1).atStartOfDay(), GONE);
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = 'ADMIN' WHERE email = ?", BEN);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "users");
    }

    @Test
    void testAnonymousLooksAnAccountUpByItsEmail() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = list(VndMediaType.USER_V1_JSON, null, "email=" + ANA);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.USER_V1_JSON, response.getContentType().split(";")[0]);
        assertEquals(1, json(response).size());
        assertEquals("Ana", json(response).get(0).path("forename").asText());
    }

    @Test
    void testTheLookupHasTheLinksOfAPublicUserAndNoPrivateOnes() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode links = json(list(VndMediaType.USER_V1_JSON, null, "email=" + ANA)).get(0).path("links");

        // 3.Assert
        assertTrue(links.path("self").asText().endsWith("/api/users/" + idOf(ANA)), links::toString);
        assertTrue(links.has("cars"), links::toString);
        assertFalse(links.has("favorites"), links::toString);
        assertFalse(links.has("reservations"), links::toString);
    }

    @ParameterizedTest
    @ValueSource(strings = {"email", "phoneNumber", "cbu", "birthDate", "blocked", "blockReason", "role",
            "latestLocale", "licenseUploaded", "identityUploaded"})
    void testTheLookupDoesNotCarryTheSensitiveFieldsOfAnAccount(final String field) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final JsonNode user = json(list(VndMediaType.USER_V1_JSON, null, "email=" + ANA)).get(0);

        // 3.Assert
        assertTrue(user.path(field).isMissingNode(), user::toString);
    }

    @Test
    void testTheLookupOfAnUnknownEmailIsNoContent() throws Exception {
        // 1.Arrange — nobody has that email

        // 2.Act
        final MockHttpServletResponse response = list(VndMediaType.USER_V1_JSON, null, "email=nobody@example.com");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testTheLookupOfADeletedAccountIsNoContent() throws Exception {
        // 1.Arrange — GONE was anonymized in setUp

        // 2.Act
        final MockHttpServletResponse response = list(VndMediaType.USER_V1_JSON, null, "email=" + GONE);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testTheLookupCannotBeNarrowedToLeakAnotherAccount() throws Exception {
        // 1.Arrange — an anonymous caller adds the roster filters to the lookup

        // 2.Act
        final MockHttpServletResponse response =
                list(VndMediaType.USER_V1_JSON, null, "email=" + ANA + "&role=admin&blocked=true");

        // 3.Assert
        assertEquals("Ana", json(response).get(0).path("forename").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "role=admin", "q=an", "page=1"})
    void testWithoutAnEmailTheAnonymousListIsUnauthorized(final String query) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = list(VndMediaType.USER_V1_JSON, null, query);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testWithoutAnEmailAnOrdinaryUserCannotListTheAccounts() throws Exception {
        // 1.Arrange — a signed-in user who is not an admin

        // 2.Act
        final MockHttpServletResponse response = list(VndMediaType.USER_V1_JSON, basic(ANA), "");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testTheRosterIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = list(VndMediaType.USER_PRIVATE_V1_JSON, null, "");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "email=" + ANA})
    void testTheRosterIsForbiddenToAnOrdinaryUserEvenForTheirOwnEmail(final String query) throws Exception {
        // 1.Arrange — a signed-in user who is not an admin

        // 2.Act
        final MockHttpServletResponse response = list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ANA), query);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAnAdminGetsTheRosterWithEveryAccountAndItsTotal() throws Exception {
        // 1.Arrange — three live accounts and one deleted in setUp

        // 2.Act
        final MockHttpServletResponse response = list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN), "");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.USER_PRIVATE_V1_JSON, response.getContentType().split(";")[0]);
        assertEquals(json(response).size(), Integer.parseInt(response.getHeader("X-Total-Count")));
    }

    @Test
    void testTheRosterCarriesThePrivateFieldsAndTheFullLinks() throws Exception {
        // 1.Arrange — the admin reads Ana

        // 2.Act
        final JsonNode ana = findByEmail(json(list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN), "q=ana")), ANA);

        // 3.Assert
        assertEquals(PHONE, ana.path("phoneNumber").asText());
        assertEquals("USER", ana.path("role").asText().toUpperCase());
        assertTrue(ana.path("links").has("favorites"), ana::toString);
    }

    @Test
    void testTheRosterFiltersByRole() throws Exception {
        // 1.Arrange — one admin among the accounts

        // 2.Act
        final JsonNode roster = json(list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN), "role=admin"));

        // 3.Assert
        assertEquals(1, roster.size());
        assertEquals(ADMIN, roster.get(0).path("email").asText());
    }

    @Test
    void testTheRosterFiltersByBlocked() throws Exception {
        // 1.Arrange — only Ben is blocked

        // 2.Act
        final JsonNode roster = json(list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN), "blocked=true"));

        // 3.Assert
        assertEquals(1, roster.size());
        assertEquals(BEN, roster.get(0).path("email").asText());
        assertTrue(roster.get(0).path("blocked").asBoolean());
    }

    @Test
    void testTheRosterWithNoMatchIsNoContent() throws Exception {
        // 1.Arrange — nobody is called like this

        // 2.Act
        final MockHttpServletResponse response =
                list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN), "q=zzzznobody");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testTheRosterIsPagedWithItsTotalAndALinkToTheNextPage() throws Exception {
        // 1.Arrange — three live accounts, a page of two

        // 2.Act
        final MockHttpServletResponse response =
                list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN), "page=1&pageSize=2");

        // 3.Assert
        assertEquals(2, json(response).size());
        assertEquals("3", response.getHeader("X-Total-Count"));
        assertTrue(String.join(",", response.getHeaders("Link")).contains("rel=\"next\""),
                () -> response.getHeaders("Link").toString());
    }

    @Test
    void testAnAdminLooksAnAccountUpByEmailInThePrivateRepresentation() throws Exception {
        // 1.Arrange — the admin asks for the private user

        // 2.Act
        final MockHttpServletResponse response =
                list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN), "email=" + ANA);

        // 3.Assert
        assertEquals(1, json(response).size());
        assertEquals(PHONE, json(response).get(0).path("phoneNumber").asText());
    }

    @Test
    void testTheRosterRefusesAnUnknownRole() throws Exception {
        // 1.Arrange — "superuser" is not a role

        // 2.Act
        final MockHttpServletResponse response =
                list(VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN), "role=superuser");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(VndMediaType.VALIDATION_ERROR_V1_JSON, response.getContentType().split(";")[0]);
    }

    @Test
    void testAPageThatIsNotANumberIsABadRequestOnThatParameter() throws Exception {
        // 1.Arrange — no session needed for the lookup

        // 2.Act
        final MockHttpServletResponse response =
                list(VndMediaType.USER_V1_JSON, null, "email=" + ANA + "&page=abc");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("page", json(response).path("errors").get(0).path("field").asText());
    }

    private MockHttpServletResponse list(final String accept, final String authorization, final String query)
            throws Exception {
        return api.get("/users", accept, authorization, request -> {
            if (!query.isEmpty()) {
                request.setQueryString(query);
            }
        });
    }

    private static JsonNode findByEmail(final JsonNode roster, final String email) {
        for (final JsonNode user : roster) {
            if (email.equals(user.path("email").asText())) {
                return user;
            }
        }
        throw new AssertionError("no " + email + " in " + roster);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private static String basic(final String email) {
        return ApiHttpClient.basic(email, PASSWORD);
    }

    private void insertAccount(final String email, final String forename, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, phone_number, password_hash, email_validated,"
                        + " member_since, user_role) VALUES (?, ?, 'Account', ?, ?, TRUE, DATE '2024-01-01', ?)",
                email, forename, PHONE, passwordEncoder.encode(PASSWORD), role);
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
