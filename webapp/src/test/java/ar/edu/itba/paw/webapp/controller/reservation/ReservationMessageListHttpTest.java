package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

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

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** The chat of a reservation: its pages, the {@code after} poll, and nothing for who does not take part. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long",
        "app.reservation.chat.history-page-size=2"
})
class ReservationMessageListHttpTest {

    private static final String OWNER = "list-owner@example.com";
    private static final String RIDER = "list-rider@example.com";
    private static final String STRANGER = "list-stranger@example.com";
    private static final String ADMIN = "list-admin@example.com";
    private static final long MISSING_RESERVATION_ID = 987654L;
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
    private long reservationId;
    private List<Long> messageIds;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(OWNER);
        insertAccount(RIDER);
        insertAccount(STRANGER);
        insertAccount(ADMIN);
        jdbcTemplate.update("UPDATE users SET user_role = 'ADMIN' WHERE email = ?", ADMIN);
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Lister', TRUE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Pager', TRUE, 'SEDAN' FROM car_brands WHERE name = 'Lister'");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain)"
                        + " SELECT id, 'LST001', 'MANUAL', 'GASOLINE' FROM users WHERE email = ?",
                OWNER);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " SELECT u.id, c.id, ?, ?, 'accepted', ?, ? FROM users u, cars c WHERE u.email = ?",
                LocalDate.now().plusDays(5).atStartOfDay(), LocalDate.now().plusDays(8).atStartOfDay(),
                LocalDate.of(2026, 3, 1).atStartOfDay(), LocalDate.of(2026, 3, 1).atStartOfDay(), RIDER);
        reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        for (int day = 2; day <= 4; day++) {
            jdbcTemplate.update(
                    "INSERT INTO reservation_messages (reservation_id, sender_user_id, body, created_at)"
                            + " SELECT r.id, r.rider_id, 'Hello', ? FROM reservations r",
                    LocalDate.of(2026, 3, day).atStartOfDay());
        }
        messageIds = jdbcTemplate.queryForList("SELECT id FROM reservation_messages ORDER BY id", Long.class);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate,
                "reservation_messages", "reservations", "cars", "car_models", "car_brands", "users");
    }

    @Test
    void testThePageLinksNameTheRequestedSize() throws Exception {
        // 1.Arrange — three messages, two per page

        // 2.Act
        final MockHttpServletResponse response = list("page=1&pageSize=2");

        // 3.Assert
        final String last = linkWithRel(response, "last");
        assertTrue(last.contains("page=2") && last.contains("pageSize=2"), last);
    }

    @Test
    void testAPagePastTheLastOneHasNoContent() throws Exception {
        // 1.Arrange — three messages

        // 2.Act
        final MockHttpServletResponse response = list("page=99");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {RIDER, OWNER, ADMIN})
    void testEveryReaderGetsAsManyMessagesAsTheyAskFor(final String viewer) throws Exception {
        // 1.Arrange — three messages, one more than the chat history size

        // 2.Act
        final MockHttpServletResponse response = list(viewer, "page=1&pageSize=3");

        // 3.Assert
        assertEquals(messageIds.size(), new ObjectMapper().readTree(response.getContentAsString()).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {RIDER, OWNER, ADMIN})
    void testAFullBatchAfterAMessageLinksToTheNextOne(final String viewer) throws Exception {
        // 1.Arrange — two messages after the first: a full batch of two

        // 2.Act
        final MockHttpServletResponse response =
                list(viewer, "after=" + messageUrn(reservationId, messageIds.get(0)));

        // 3.Assert
        assertTrue(linkWithRel(response, "next").endsWith(messageUrn(reservationId, messageIds.get(2))),
                linkWithRel(response, "next"));
    }

    @Test
    void testTheLastBatchHasNoNextLink() throws Exception {
        // 1.Arrange — only one message after the second

        // 2.Act
        final MockHttpServletResponse response = list("after=" + messageUrn(reservationId, messageIds.get(1)));

        // 3.Assert
        assertNull(linkWithRel(response, "next"));
    }

    @Test
    void testAMessageWithoutTextOrFileIsRejectedOnTheBody() throws Exception {
        // 1.Arrange — a blank text and no file
        final String body = "--chat\r\nContent-Disposition: form-data; name=\"body\"\r\n\r\n \r\n--chat--\r\n";

        // 2.Act
        final MockHttpServletResponse response = api.post("/reservations/" + reservationId + "/messages",
                "multipart/form-data; boundary=chat", body,
                VndMediaType.MESSAGE_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"field\":\"body\""));
    }

    @Test
    void testAMessageOfAnotherReservationIsABadRequest() throws Exception {
        // 1.Arrange — a URN that names another reservation's chat

        // 2.Act
        final MockHttpServletResponse response = list("after=" + messageUrn(reservationId + 1, messageIds.get(0)));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testAStrangerCannotReadTheChat() throws Exception {
        // 1.Arrange — an account that neither rents the car nor owns it

        // 2.Act
        final MockHttpServletResponse response = api.get("/reservations/" + reservationId + "/messages",
                VndMediaType.MESSAGE_LIST_V1_JSON, ApiHttpClient.basic(STRANGER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAStrangerCannotReadOneMessage() throws Exception {
        // 1.Arrange — an account that neither rents the car nor owns it

        // 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + reservationId + "/messages/" + messageIds.get(0),
                VndMediaType.MESSAGE_V1_JSON, ApiHttpClient.basic(STRANGER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAStrangerCannotWriteInTheChat() throws Exception {
        // 1.Arrange
        final String body = "--chat\r\nContent-Disposition: form-data; name=\"body\"\r\n\r\nLet me in\r\n--chat--\r\n";

        // 2.Act
        final MockHttpServletResponse response = api.post("/reservations/" + reservationId + "/messages",
                "multipart/form-data; boundary=chat", body,
                VndMediaType.MESSAGE_V1_JSON, ApiHttpClient.basic(STRANGER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(messageIds.size(), JdbcTestUtils.countRowsInTable(jdbcTemplate, "reservation_messages"));
    }

    @ParameterizedTest
    @ValueSource(strings = {RIDER, ADMIN})
    void testTheChatOfAMissingReservationIsNotFound(final String viewer) throws Exception {
        // 1.Arrange — no reservation has that id

        // 2.Act
        final MockHttpServletResponse response = api.get("/reservations/" + MISSING_RESERVATION_ID + "/messages",
                VndMediaType.MESSAGE_LIST_V1_JSON, ApiHttpClient.basic(viewer, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {RIDER, ADMIN})
    void testThePollOfAMissingReservationIsNotFound(final String viewer) throws Exception {
        // 1.Arrange
        final String after = "after=" + messageUrn(MISSING_RESERVATION_ID, messageIds.get(0));

        // 2.Act
        final MockHttpServletResponse response = api.get("/reservations/" + MISSING_RESERVATION_ID + "/messages",
                VndMediaType.MESSAGE_LIST_V1_JSON, ApiHttpClient.basic(viewer, PASSWORD),
                request -> request.setQueryString(after));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {RIDER, ADMIN})
    void testAMessageOfAMissingReservationIsNotFound(final String viewer) throws Exception {
        // 1.Arrange — no reservation has that id

        // 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + MISSING_RESERVATION_ID + "/messages/" + messageIds.get(0),
                VndMediaType.MESSAGE_V1_JSON, ApiHttpClient.basic(viewer, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testNobodyWritesInTheChatOfAMissingReservation() throws Exception {
        // 1.Arrange
        final String body = "--chat\r\nContent-Disposition: form-data; name=\"body\"\r\n\r\nHello\r\n--chat--\r\n";

        // 2.Act
        final MockHttpServletResponse response = api.post("/reservations/" + MISSING_RESERVATION_ID + "/messages",
                "multipart/form-data; boundary=chat", body,
                VndMediaType.MESSAGE_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAnEmptyAttachmentIsRejectedAndNothingIsSent() throws Exception {
        // 1.Arrange — a text and a file of no bytes
        final String body = "--chat\r\nContent-Disposition: form-data; name=\"body\"\r\n\r\nSee attached\r\n"
                + "--chat\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.pdf\"\r\n"
                + "Content-Type: application/pdf\r\n\r\n\r\n--chat--\r\n";

        // 2.Act
        final MockHttpServletResponse response = api.post("/reservations/" + reservationId + "/messages",
                "multipart/form-data; boundary=chat", body,
                VndMediaType.MESSAGE_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentAsString().contains("reservation.chat.attachmentEmpty"));
        assertEquals(messageIds.size(), JdbcTestUtils.countRowsInTable(jdbcTemplate, "reservation_messages"));
    }

    private MockHttpServletResponse list(final String query) throws Exception {
        return list(RIDER, query);
    }

    private MockHttpServletResponse list(final String viewer, final String query) throws Exception {
        return api.get("/reservations/" + reservationId + "/messages", VndMediaType.MESSAGE_LIST_V1_JSON,
                ApiHttpClient.basic(viewer, PASSWORD), request -> request.setQueryString(query));
    }

    private static String messageUrn(final long reservation, final long message) {
        return "/paw-2026a-08/api/reservations/" + reservation + "/messages/" + message;
    }

    /** The URI of the {@code Link} header with {@code rel}, or {@code null} when there is none. */
    private static String linkWithRel(final MockHttpServletResponse response, final String rel) {
        for (final String header : response.getHeaders("Link")) {
            for (final String link : header.split(",\\s*(?=<)")) {
                if (link.contains("rel=\"" + rel + "\"")) {
                    return URLDecoder.decode(
                            link.substring(link.indexOf('<') + 1, link.indexOf('>')),
                            StandardCharsets.UTF_8);
                }
            }
        }
        return null;
    }

    private void insertAccount(final String email) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                email, passwordEncoder.encode(PASSWORD));
    }
}
