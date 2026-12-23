package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

/** An admin pauses a car with a paid reservation: the API says who cancelled it, and the owner still owes the refund. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationAdminPauseHttpTest {

    private static final String OWNER = "pause-owner@example.com";
    private static final String RIDER = "pause-rider@example.com";
    private static final String ADMIN = "pause-admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PDF = "%PDF-1.4\n%refund\n";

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
        insertAccount(OWNER, "USER");
        insertAccount(RIDER, "USER");
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'PAU001', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at)"
                        + " VALUES (?, 'paid.pdf', 'application/pdf', ?, 1, ?)",
                idOf(RIDER), new byte[] {1}, now);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at,"
                        + " payment_receipt_file_id)"
                        + " SELECT ?, c.id, ?, ?, 'accepted', ?, ?, f.id FROM cars c, stored_files f"
                        + " WHERE c.plate = 'PAU001' AND f.file_name = 'paid.pdf'",
                idOf(RIDER), now.plusDays(10), now.plusDays(12), now, now);
        reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reservations", "stored_files", "cars", "users");
    }

    @Test
    void testTheRiderReadsThatAnAdminCancelled() throws Exception {
        // 1.Arrange
        pauseCarAsAdmin();

        // 2.Act
        final JsonNode reservation = readReservation(RIDER);

        // 3.Assert
        assertEquals("cancelled_by_admin", reservation.path("status").asText());
        assertTrue(reservation.path("paymentRefundRequired").asBoolean());
    }

    @Test
    void testTheOwnerStoresTheRefundReceiptOfAReservationAnAdminCancelled() throws Exception {
        // 1.Arrange
        pauseCarAsAdmin();

        // 2.Act
        final MockHttpServletResponse response = api.put(
                "/reservations/" + reservationId + "/refund-receipt", "application/pdf", PDF, null,
                ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus(), response.getContentAsString());
    }

    @Test
    void testAParticipantCannotCancelInTheNameOfAnAdmin() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.patch(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON,
                "{\"status\": \"cancelled_by_admin\"}", VndMediaType.RESERVATION_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("accepted", readReservation(OWNER).path("status").asText());
    }

    private void pauseCarAsAdmin() throws Exception {
        final long carId = jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = 'PAU001'", Long.class);
        final MockHttpServletResponse response = api.patch(
                "/cars/" + carId, VndMediaType.CAR_V1_JSON, "{\"status\": \"admin_paused\"}",
                VndMediaType.CAR_PRIVATE_V1_JSON, ApiHttpClient.basic(ADMIN, PASSWORD));
        assertEquals(HttpServletResponse.SC_OK, response.getStatus(), response.getContentAsString());
    }

    private JsonNode readReservation(final String signedInAs) throws Exception {
        return new ObjectMapper().readTree(api.get(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON,
                ApiHttpClient.basic(signedInAs, PASSWORD)).getContentAsString());
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
