package ar.edu.itba.paw.webapp.controller.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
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
 * Who gets which representation of {@code GET /users/{id}}, through the real filters down to an in-memory
 * database where the rider has one finished reservation on the owner's car.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserContactHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String OWNER = "owner@example.com";
    private static final String RIDER = "rider@example.com";
    private static final String STRANGER = "stranger@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PHONE = "1155550000";
    private static final String ABOUT = "I rent my car on weekends";
    private static final long MISSING_USER_ID = 999_999L;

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
        insertAccount(OWNER, "USER");
        insertAccount(RIDER, "USER");
        insertAccount(STRANGER, "USER");
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'CON001', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " SELECT ?, id, ?, ?, 'finished', ?, ? FROM cars WHERE plate = 'CON001'",
                idOf(RIDER),
                LocalDate.of(2026, 4, 1).atStartOfDay(),
                LocalDate.of(2026, 4, 3).atStartOfDay(),
                LocalDate.of(2026, 3, 1).atStartOfDay(),
                LocalDate.of(2026, 3, 1).atStartOfDay());
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reservations", "cars", "users");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"*/*", "application/*", "text/html, */*;q=0.8", VndMediaType.USER_V1_JSON})
    void testAnyoneGetsThePublicProfileUnlessTheyAskForAnother(final String accept) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get(userPath(OWNER), accept, null);

        // 3.Assert
        assertAnswered(VndMediaType.USER_V1_JSON, response);
        assertTrue(json(response).path("email").isMissingNode());
    }

    @Test
    void testThePublicProfileTellsWhatTheUserWroteAboutThemselves() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE users SET about = ? WHERE email = ?", ABOUT, OWNER);

        // 2.Act
        final MockHttpServletResponse response = api.get(userPath(OWNER), VndMediaType.USER_V1_JSON, null);

        // 3.Assert
        assertEquals(ABOUT, json(response).path("about").asText());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"*/*", "application/*"})
    void testAParticipantWithAWildcardGetsThePublicProfile(final String accept) throws Exception {
        // 1.Arrange — the rider may read the contact, but does not ask for it

        // 2.Act
        final MockHttpServletResponse response = api.get(userPath(OWNER), accept, basic(RIDER));

        // 3.Assert
        assertAnswered(VndMediaType.USER_V1_JSON, response);
    }

    @ParameterizedTest
    @CsvSource({
            RIDER + "," + OWNER,
            OWNER + "," + RIDER,
            OWNER + "," + OWNER,
            ADMIN + "," + OWNER
    })
    void testContactIsAnsweredToTheOtherParticipantThemselvesAndAnAdmin(final String viewer, final String user)
            throws Exception {
        // 1.Arrange — the reservation of setUp

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(user), VndMediaType.USER_CONTACT_V1_JSON, basic(viewer));

        // 3.Assert
        assertAnswered(VndMediaType.USER_CONTACT_V1_JSON, response);
        assertEquals(user, json(response).path("email").asText());
        assertEquals(PHONE, json(response).path("phoneNumber").asText());
    }

    @Test
    void testContactIsNotKeptBySharedCaches() throws Exception {
        // 1.Arrange — the reservation of setUp

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(OWNER), VndMediaType.USER_CONTACT_V1_JSON, basic(RIDER));

        // 3.Assert
        assertTrue(response.getHeader("Cache-Control").contains("private"));
        assertTrue(String.join(",", response.getHeaders("Vary")).contains("Authorization"));
    }

    @Test
    void testContactVariesOnAccept() throws Exception {
        // 1.Arrange — the reservation of setUp

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(OWNER), VndMediaType.USER_CONTACT_V1_JSON, basic(RIDER));

        // 3.Assert
        final List<String> vary = Arrays.stream(String.join(",", response.getHeaders("Vary")).split(","))
                .map(String::trim)
                .toList();
        assertTrue(vary.contains("Accept"), vary::toString);
    }

    @Test
    void testContactOfADeletedAccountHasNoEmailNorPhone() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE users SET deleted_at = ? WHERE email = ?",
                LocalDate.of(2026, 5, 1).atStartOfDay(), OWNER);

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(OWNER), VndMediaType.USER_CONTACT_V1_JSON, basic(RIDER));

        // 3.Assert
        assertAnswered(VndMediaType.USER_CONTACT_V1_JSON, response);
        assertTrue(json(response).path("deleted").asBoolean());
        assertTrue(json(response).path("email").isNull());
        assertTrue(json(response).path("phoneNumber").isNull());
    }

    @ParameterizedTest
    @ValueSource(strings = {OWNER, RIDER})
    void testContactIsForbiddenToAThirdParty(final String user) throws Exception {
        // 1.Arrange — the stranger shares no reservation with either

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(user), VndMediaType.USER_CONTACT_V1_JSON, basic(STRANGER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testTheOwnerReadsWhereToSendTheRefundOfACancelledReservation() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE users SET cbu = '1234567890123456789012' WHERE email = ?", RIDER);
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider', payment_refund_required = TRUE");

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(RIDER), VndMediaType.USER_CONTACT_V1_JSON, basic(OWNER));

        // 3.Assert
        assertAnswered(VndMediaType.USER_CONTACT_V1_JSON, response);
        assertEquals("1234567890123456789012", json(response).get("cbu").asText());
    }

    @Test
    void testContactIsForbiddenOnceTheirOnlyReservationWasCancelled() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE reservations SET status = 'cancelled_by_rider'");

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(OWNER), VndMediaType.USER_CONTACT_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {VndMediaType.USER_CONTACT_V1_JSON, VndMediaType.USER_PRIVATE_V1_JSON})
    void testContactAndPrivateNeedASession(final String accept) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get(userPath(OWNER), accept, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {ADMIN, STRANGER})
    void testContactOfAMissingUserIsNotFound(final String viewer) throws Exception {
        // 1.Arrange — no user has MISSING_USER_ID

        // 2.Act
        final MockHttpServletResponse response =
                api.get("/users/" + MISSING_USER_ID, VndMediaType.USER_CONTACT_V1_JSON, basic(viewer));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testContactOfAMissingUserNeedsASession() throws Exception {
        // 1.Arrange — no session, and no user has MISSING_USER_ID

        // 2.Act
        final MockHttpServletResponse response =
                api.get("/users/" + MISSING_USER_ID, VndMediaType.USER_CONTACT_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testPrivateOfAMissingUserIsNotFound() throws Exception {
        // 1.Arrange — no user has MISSING_USER_ID

        // 2.Act
        final MockHttpServletResponse response =
                api.get("/users/" + MISSING_USER_ID, VndMediaType.USER_PRIVATE_V1_JSON, basic(ADMIN));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {OWNER, ADMIN})
    void testPrivateIsAnsweredToThemselvesAndAnAdmin(final String viewer) throws Exception {
        // 1.Arrange — the accounts of setUp

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(OWNER), VndMediaType.USER_PRIVATE_V1_JSON, basic(viewer));

        // 3.Assert
        assertAnswered(VndMediaType.USER_PRIVATE_V1_JSON, response);
    }

    @Test
    void testPrivateIsForbiddenToTheOtherParticipant() throws Exception {
        // 1.Arrange — the reservation of setUp opens the contact, not the private profile

        // 2.Act
        final MockHttpServletResponse response =
                api.get(userPath(OWNER), VndMediaType.USER_PRIVATE_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    private static void assertAnswered(final String mediaType, final MockHttpServletResponse response) {
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(mediaType, response.getContentType().split(";")[0]);
    }

    private String userPath(final String email) {
        return "/users/" + idOf(email);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private static String basic(final String email) {
        return ApiHttpClient.basic(email, PASSWORD);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, phone_number, password_hash, email_validated,"
                        + " member_since, user_role) VALUES (?, 'Test', 'Account', ?, ?, TRUE, DATE '2024-01-01', ?)",
                email, PHONE, passwordEncoder.encode(PASSWORD), role);
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
