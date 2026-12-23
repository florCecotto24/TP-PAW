package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;

import javax.persistence.EntityManagerFactory;
import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.web.context.WebApplicationContext;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * The chat and the receipts read the reservation once per request: the copy the access check loads serves the
 * service too, for the rider and for the owner.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationSingleReadHttpTest {

    private static final String OWNER = "single-owner@example.com";
    private static final String RIDER = "single-rider@example.com";
    private static final String PASSWORD = "secret-pass-12";

    @Autowired
    private DataSource dataSource;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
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
    private Statistics statistics;
    private long reservationId;
    private long messageId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(OWNER);
        insertAccount(RIDER);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'ONE001', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at,"
                        + " payment_receipt_file_id, payment_refund_receipt_file_id)"
                        + " SELECT ?, id, ?, ?, 'accepted', ?, ?, ?, ? FROM cars WHERE plate = 'ONE001'",
                idOf(RIDER), now.plusDays(10), now.plusDays(12), now, now,
                insertFile(RIDER, "payment.pdf"), insertFile(OWNER, "refund.pdf"));
        reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        jdbcTemplate.update(
                "INSERT INTO reservation_messages (reservation_id, sender_user_id, body, attachment_file_id, created_at)"
                        + " VALUES (?, ?, 'Hello', ?, ?)",
                reservationId, idOf(RIDER), insertFile(RIDER, "chat.pdf"), now);
        messageId = jdbcTemplate.queryForObject("SELECT id FROM reservation_messages", Long.class);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
    }

    @AfterEach
    void tearDown() {
        statistics.setStatisticsEnabled(false);
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate,
                "reservation_messages", "reservations", "stored_files", "cars", "users");
    }

    @ParameterizedTest
    @CsvSource({
        RIDER + ", /messages", OWNER + ", /messages",
        RIDER + ", /messages/{message}", OWNER + ", /messages/{message}",
        RIDER + ", /messages/{message}/attachment", OWNER + ", /messages/{message}/attachment",
        RIDER + ", /payment-receipt", OWNER + ", /payment-receipt",
        RIDER + ", /refund-receipt", OWNER + ", /refund-receipt"})
    void testAParticipantRequestReadsTheReservationOnce(final String viewer, final String path) throws Exception {
        // 1.Arrange
        final String uri = "/reservations/" + reservationId + path.replace("{message}", String.valueOf(messageId));

        // 2.Act
        final MockHttpServletResponse response = api.get(uri, "*/*", ApiHttpClient.basic(viewer, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus(), response.getContentAsString());
        assertEquals(1, reservationReads());
    }

    @Test
    void testMarkingAMessageAsSeenReadsTheReservationOnce() throws Exception {
        // 1.Arrange
        final String uri = "/reservations/" + reservationId + "/messages/" + messageId;

        // 2.Act
        final MockHttpServletResponse response = api.patch(uri, VndMediaType.MESSAGE_V1_JSON, "{\"seen\": true}",
                VndMediaType.MESSAGE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus(), response.getContentAsString());
        assertEquals(1, reservationReads());
    }

    /**
     * Reservations read from the database, plus the JPQL queries for one: a query for a reservation that is
     * already loaded reaches the database, but Hibernate does not count it as another load.
     */
    private long reservationReads() {
        final long queries = Arrays.stream(statistics.getQueries())
                .filter(query -> query.startsWith("FROM Reservation r "))
                .mapToLong(query -> statistics.getQueryStatistics(query).getExecutionCount())
                .sum();
        return statistics.getEntityStatistics(Reservation.class.getName()).getLoadCount() + queries;
    }

    private long insertFile(final String uploader, final String name) {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at)"
                        + " VALUES (?, ?, 'application/pdf', X'01', 1, NOW())",
                idOf(uploader), name);
        return jdbcTemplate.queryForObject("SELECT id FROM stored_files WHERE file_name = ?", Long.class, name);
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
