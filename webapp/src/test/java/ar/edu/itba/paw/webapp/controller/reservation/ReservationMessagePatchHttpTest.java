package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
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

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** {@code PATCH /reservations/{id}/messages/{messageId}} by the recipient: {@code seen} is all it can change. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationMessagePatchHttpTest {

    private static final String OWNER = "owner@example.com";
    private static final String RIDER = "rider@example.com";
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
        insertAccount(OWNER);
        insertAccount(RIDER);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Chatty', TRUE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Talker', TRUE, 'SEDAN' FROM car_brands WHERE name = 'Chatty'");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain)"
                        + " SELECT id, 'MSG001', 'MANUAL', 'GASOLINE' FROM users WHERE email = ?",
                OWNER);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " SELECT u.id, c.id, ?, ?, 'accepted', ?, ? FROM users u, cars c WHERE u.email = ?",
                LocalDate.now().plusDays(5).atStartOfDay(), LocalDate.now().plusDays(8).atStartOfDay(),
                LocalDate.of(2026, 3, 1).atStartOfDay(), LocalDate.of(2026, 3, 1).atStartOfDay(), RIDER);
        jdbcTemplate.update(
                "INSERT INTO reservation_messages (reservation_id, sender_user_id, body, created_at)"
                        + " SELECT r.id, r.rider_id, 'Hello', ? FROM reservations r",
                LocalDate.of(2026, 3, 2).atStartOfDay());
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate,
                "reservation_messages", "reservations", "cars", "car_models", "car_brands", "users");
    }

    @Test
    void testTheRecipientMarksTheMessageAsSeen() throws Exception {
        // 1.Arrange — the message of setUp

        // 2.Act
        final MockHttpServletResponse response = patch("{\"seen\": true}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(isSeen());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"seen\": true, \"body\": \"Another text\"}",
        "{\"seen\": true, \"senderForename\": \"Ada\"}",
        "{\"seen\": true, \"links\": {}}"
    })
    void testAnyOtherFieldIsABadRequestThatChangesNothing(final String body) throws Exception {
        // 1.Arrange — the message of setUp

        // 2.Act
        final MockHttpServletResponse response = patch(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertFalse(isSeen());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"seen\": false}", "{\"seen\": null}", "{}"})
    void testAMessageCanOnlyBeMarkedAsSeen(final String body) throws Exception {
        // 1.Arrange — the message of setUp

        // 2.Act
        final MockHttpServletResponse response = patch(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentAsString(StandardCharsets.UTF_8).contains("\"field\":\"seen\""));
        assertFalse(isSeen());
    }

    private MockHttpServletResponse patch(final String body) throws Exception {
        final Long reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        final Long messageId = jdbcTemplate.queryForObject("SELECT id FROM reservation_messages", Long.class);
        return api.patch(
                "/reservations/" + reservationId + "/messages/" + messageId,
                VndMediaType.MESSAGE_V1_JSON, body, VndMediaType.MESSAGE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private boolean isSeen() {
        return Boolean.TRUE.equals(
                jdbcTemplate.queryForObject("SELECT seen FROM reservation_messages", Boolean.class));
    }

    private void insertAccount(final String email) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                email, passwordEncoder.encode(PASSWORD));
    }
}
