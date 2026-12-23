package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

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

/**
 * The payment receipt {@code PUT} only stores the file, and the rider accepts the reservation with a
 * {@code PATCH} of its status, through the real filters down to an in-memory database.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationPaymentReceiptHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String OWNER = "owner@example.com";
    private static final String RIDER = "rider@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PDF = "%PDF-1.4\n%receipt\n";
    private static final String ACCEPT_BODY = "{\"status\":\"accepted\"}";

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

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(OWNER);
        insertAccount(RIDER);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'PAY001', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at,"
                        + " payment_proof_deadline_at)"
                        + " SELECT ?, id, ?, ?, 'pending', ?, ?, ? FROM cars WHERE plate = 'PAY001'",
                idOf(RIDER),
                now.plusDays(10),
                now.plusDays(12),
                now,
                now,
                now.plusDays(1));
        reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reservations", "stored_files", "cars", "users");
    }

    @Test
    void testTheFirstReceiptIsCreatedAtItsOwnUri() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = putReceipt();

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertTrue(response.getHeader("Location").endsWith("/reservations/" + reservationId + "/payment-receipt"));
    }

    @Test
    void testASecondReceiptReplacesTheFirst() throws Exception {
        // 1.Arrange
        putReceipt();

        // 2.Act
        final MockHttpServletResponse response = putReceipt();

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testStoringTheReceiptLeavesTheReservationPending() throws Exception {
        // 1.Arrange / 2.Act
        putReceipt();

        // 3.Assert
        assertEquals("pending", statusOfTheReservation());
    }

    @Test
    void testAcceptingWithoutAReceiptIsAConflict() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = patchStatus(RIDER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("reservation.paymentReceipt.required",
                MAPPER.readTree(response.getContentAsString(StandardCharsets.UTF_8)).path("code").asText());
    }

    @Test
    void testTheRiderAcceptsTheReservationWithTheStoredReceipt() throws Exception {
        // 1.Arrange
        putReceipt();

        // 2.Act
        final MockHttpServletResponse response = patchStatus(RIDER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("accepted", statusOfTheReservation());
    }

    @Test
    void testTheOwnerCannotAcceptForTheRider() throws Exception {
        // 1.Arrange
        putReceipt();

        // 2.Act
        final MockHttpServletResponse response = patchStatus(OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAReceiptOfAnotherTypeIsUnsupported() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.put(
                "/reservations/" + reservationId + "/payment-receipt",
                "application/octet-stream",
                PDF,
                null,
                ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", "image/png"})
    void testThePdfReceiptIsNotServedToAClientThatAcceptsOtherTypes(final String accept) throws Exception {
        // 1.Arrange
        putReceipt();

        // 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + reservationId + "/payment-receipt", accept,
                ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @Test
    void testTheReceiptIsDownloadedWithTheExtensionOfItsType() throws Exception {
        // 1.Arrange
        putReceipt();

        // 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + reservationId + "/payment-receipt", "*/*", ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertTrue(response.getHeader("Content-Disposition").contains("payment-receipt.pdf"),
                response.getHeader("Content-Disposition"));
    }

    private MockHttpServletResponse putReceipt() throws Exception {
        return api.put(
                "/reservations/" + reservationId + "/payment-receipt",
                "application/pdf",
                PDF,
                null,
                ApiHttpClient.basic(RIDER, PASSWORD));
    }

    private MockHttpServletResponse patchStatus(final String email) throws Exception {
        return api.patch(
                "/reservations/" + reservationId,
                VndMediaType.RESERVATION_V1_JSON,
                ACCEPT_BODY,
                VndMediaType.RESERVATION_V1_JSON,
                ApiHttpClient.basic(email, PASSWORD));
    }

    private String statusOfTheReservation() {
        return jdbcTemplate.queryForObject("SELECT status FROM reservations WHERE id = ?", String.class, reservationId);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private void insertAccount(final String email) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                email, passwordEncoder.encode(PASSWORD));
    }
}
