package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Timestamp;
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

/**
 * {@code GET /cars/{id}/earnings}: exposes per-car earnings metrics strictly to the car's owner and
 * administrators.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarEarningsHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String OWNER = "earnings-owner@example.com";
    private static final String RIDER = "earnings-rider@example.com";
    private static final String STRANGER = "earnings-stranger@example.com";
    private static final String ADMIN = "earnings-admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final long MISSING_ID = 999_999L;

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
    private long carId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(OWNER, "USER");
        insertAccount(RIDER, "USER");
        insertAccount(ADMIN, "ADMIN");
        carId = insertCar("EAR001");
        final long riderId = idOf(RIDER);
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        final OffsetDateTime nextStart = now.plusDays(10);

        insertReservation(riderId, "pending", new BigDecimal("1000.00"),
                now.plusDays(2), now.plusDays(4), now);
        insertReservation(riderId, "accepted", new BigDecimal("2500.00"),
                nextStart, nextStart.plusDays(2), now);
        insertReservation(riderId, "started", new BigDecimal("3500.00"),
                now.minusDays(1), now.plusDays(2), now);
        insertReservation(riderId, "finished", new BigDecimal("4000.00"),
                now.minusDays(45), now.minusDays(42), now.minusDays(50));
        insertReservation(riderId, "cancelled_by_rider", new BigDecimal("900.00"),
                now.minusDays(35), now.minusDays(33), now.minusDays(40));
        insertReservation(riderId, "cancelled_by_owner", new BigDecimal("800.00"),
                now.minusDays(30), now.minusDays(28), now.minusDays(40));

        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reservations", "cars", "users");
    }

    @Test
    void testOwnerGetsCarEarningsSummaryWithTotalsAndMergedStatusCounts() throws Exception {
        // 1.Arrange — reservations seeded in setUp

        // 2.Act
        final MockHttpServletResponse response =
                api.get(earningsPath(carId), VndMediaType.CAR_EARNINGS_V1_JSON, basic(OWNER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.CAR_EARNINGS_V1_JSON, response.getContentType().split(";")[0]);
        final JsonNode body = json(response);
        assertEquals(0, new BigDecimal("10000.00").compareTo(body.path("totalEarnings").decimalValue()));
        assertEquals(0, new BigDecimal("6000.00").compareTo(body.path("pendingEarnings").decimalValue()));
        assertEquals(4L, body.path("totalDaysRented").asLong());
        assertEquals(6L, body.path("totalReservations").asLong());
        assertEquals(3L, body.path("reservationsThisMonth").asLong());
        assertTrue(body.path("nextReservationDate").isTextual(), body::toString);
        final JsonNode counts = body.path("reservationsByStatus");
        assertEquals(1L, counts.path("pending").asLong());
        assertEquals(1L, counts.path("accepted").asLong());
        assertEquals(1L, counts.path("started").asLong());
        assertEquals(1L, counts.path("finished").asLong());
        assertEquals(2L, counts.path("cancelled").asLong());
        assertTrue(body.path("links").path("self").asText().endsWith("/api/cars/" + carId + "/earnings"),
                body::toString);
        assertTrue(body.path("links").path("car").asText().endsWith("/api/cars/" + carId), body::toString);
    }

    @Test
    void testAdminGetsCarEarningsSummary() throws Exception {
        // 1.Arrange — reservations seeded in setUp

        // 2.Act
        final MockHttpServletResponse response =
                api.get(earningsPath(carId), VndMediaType.CAR_EARNINGS_V1_JSON, basic(ADMIN));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final JsonNode body = json(response);
        assertEquals(0, new BigDecimal("10000.00").compareTo(body.path("totalEarnings").decimalValue()));
        assertEquals(6L, body.path("totalReservations").asLong());
    }

    @Test
    void testAnotherAuthenticatedUserIsForbiddenFromCarEarnings() throws Exception {
        // 1.Arrange — rider is neither owner nor admin

        // 2.Act
        final MockHttpServletResponse response =
                api.get(earningsPath(carId), VndMediaType.CAR_EARNINGS_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertNull(response.getHeader("WWW-Authenticate"));
    }

    @Test
    void testCarEarningsOfACarTheUserCannotSeeAreNotFound() throws Exception {
        // 1.Arrange
        insertAccount(STRANGER, "USER");
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE id = ?", carId);

        // 2.Act
        final MockHttpServletResponse response =
                api.get(earningsPath(carId), VndMediaType.CAR_EARNINGS_V1_JSON, basic(STRANGER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAnonymousRequestForCarEarningsIsUnauthorized() throws Exception {
        // 1.Arrange — no Authorization header

        // 2.Act
        final MockHttpServletResponse response =
                api.get(earningsPath(carId), VndMediaType.CAR_EARNINGS_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertTrue(response.getHeader("WWW-Authenticate").startsWith("Bearer"));
    }

    @Test
    void testNonExistentCarEarningsIsNotFound() throws Exception {
        // 1.Arrange — no car exists with MISSING_ID

        // 2.Act
        final MockHttpServletResponse response =
                api.get(earningsPath(MISSING_ID), VndMediaType.CAR_EARNINGS_V1_JSON, basic(OWNER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    private static String earningsPath(final long id) {
        return "/cars/" + id + "/earnings";
    }

    private void insertReservation(
            final long riderId,
            final String status,
            final BigDecimal totalPrice,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final OffsetDateTime createdAt) {
        jdbcTemplate.update(
                "INSERT INTO reservations (car_id, rider_id, start_date, end_date, status, total_price,"
                        + " created_at, updated_at, car_returned) VALUES (?, ?, ?, ?, ?, ?, ?, ?, FALSE)",
                carId, riderId,
                Timestamp.from(startDate.toInstant()),
                Timestamp.from(endDate.toInstant()),
                status, totalPrice,
                Timestamp.from(createdAt.toInstant()),
                Timestamp.from(createdAt.toInstant()));
    }

    private long insertCar(final String plate) {
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, ?, 'MANUAL', 'GASOLINE')",
                idOf(OWNER), plate);
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private static String basic(final String email) {
        return ApiHttpClient.basic(email, PASSWORD);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated,"
                        + " member_since, user_role) VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
