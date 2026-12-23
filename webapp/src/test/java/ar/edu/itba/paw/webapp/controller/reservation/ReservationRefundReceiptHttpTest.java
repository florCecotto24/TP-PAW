package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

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

import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * The refund receipt {@code PUT} of a reservation the owner cancelled after it was paid: the owner stores it, the
 * rider may not.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationRefundReceiptHttpTest {

    private static final String OWNER = "refund-owner@example.com";
    private static final String RIDER = "refund-rider@example.com";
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
        insertAccount(OWNER);
        insertAccount(RIDER);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'REF001', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at,"
                        + " payment_refund_required, refund_proof_deadline_at)"
                        + " SELECT ?, id, ?, ?, 'cancelled_by_owner', ?, ?, TRUE, ? FROM cars WHERE plate = 'REF001'",
                idOf(RIDER), now.plusDays(10), now.plusDays(12), now, now, now.plusDays(1));
        reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reservations", "stored_files", "cars", "users");
    }

    @Test
    void testTheOwnerStoresTheRefundReceipt() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = putReceipt(OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus(), response.getContentAsString());
    }

    @Test
    void testTheStoredRefundReceiptIsLinkedToTheReservation() throws Exception {
        // 1.Arrange / 2.Act
        putReceipt(OWNER);

        // 3.Assert
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT payment_refund_receipt_file_id FROM reservations WHERE id = ?", Long.class, reservationId));
    }

    @Test
    void testTheRiderCannotStoreTheRefundReceipt() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = putReceipt(RIDER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    private MockHttpServletResponse putReceipt(final String email) throws Exception {
        return api.put(
                "/reservations/" + reservationId + "/refund-receipt",
                "application/pdf",
                PDF,
                null,
                ApiHttpClient.basic(email, PASSWORD));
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
