package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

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

import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * {@code POST /reservations}: a rider with their documents books a published period and gets 201 with the new
 * reservation's URN; a rider without documents is refused with 403, and a body naming a car that does not exist is
 * a 400.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationCreateHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OWNER = "create-owner@example.com";
    private static final String RIDER = "create-rider@example.com";
    private static final String UNDOCUMENTED = "create-undocumented@example.com";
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
    private String body;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(OWNER);
        insertAccount(RIDER);
        insertAccount(UNDOCUMENTED);
        jdbcTemplate.update(
                "UPDATE users SET license_file_id = ?, identity_file_id = ? WHERE email = ?",
                insertFile(RIDER, "license.pdf"), insertFile(RIDER, "identity.pdf"), RIDER);
        jdbcTemplate.update("UPDATE users SET cbu = '0000003100010000000001' WHERE email = ?", OWNER);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'NEW001', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        final long carId = jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = 'NEW001'", Long.class);
        final LocalDate today = LocalDate.now(AppTimezone.WALL_ZONE);
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        // An explicit id: the test schema numbers this identity from 0, and a URN id must be positive
        final long availabilityId = 9001L;
        jdbcTemplate.update(
                "INSERT INTO car_availability (id, car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, check_in_time, check_out_time) VALUES (?, ?, ?, ?, ?, ?, 100.00,"
                        + " 'Calle', '10:00:00', '18:00:00')",
                availabilityId, carId, today, today.plusDays(30), now, now);
        body = "{\"carUri\":\"/cars/" + carId + "\","
                + "\"availabilityUri\":\"/cars/" + carId + "/availabilities/" + availabilityId + "\","
                + "\"startDate\":\"" + wall(today.plusDays(10), LocalTime.of(10, 0)) + "\","
                + "\"endDate\":\"" + wall(today.plusDays(12), LocalTime.of(18, 0)) + "\"}";
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "reservations_availabilities", "reservations", "car_availability", "cars");
        jdbcTemplate.update("UPDATE users SET license_file_id = NULL, identity_file_id = NULL");
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "stored_files", "users");
    }

    @Test
    void testARiderWithTheirDocumentsCreatesAReservation() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = create(RIDER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus(), response.getContentAsString());
    }

    @Test
    void testTheCreatedReservationIsAtItsLocation() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = create(RIDER);

        // 3.Assert
        final long reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        assertTrue(response.getHeader("Location").endsWith("/reservations/" + reservationId),
                response.getHeader("Location"));
    }

    @Test
    void testTheCreatedReservationReadsTheSameAtItsLocation() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse created = create(RIDER);
        final long reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);

        // 2.Act
        final MockHttpServletResponse read = api.get("/reservations/" + reservationId,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(JSON.readTree(created.getContentAsString()), JSON.readTree(read.getContentAsString()));
    }

    @Test
    void testTheCreatedReservationWaitsForThePayment() throws Exception {
        // 1.Arrange / 2.Act
        create(RIDER);

        // 3.Assert
        assertEquals("pending", jdbcTemplate.queryForObject(
                "SELECT status FROM reservations WHERE rider_id = ?", String.class, idOf(RIDER)));
    }

    @Test
    void testARiderWithoutDocumentsIsForbidden() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = create(UNDOCUMENTED);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testABodyNamingAMissingCarIsABadRequest() throws Exception {
        // 1.Arrange
        final long missingCarId = jdbcTemplate.queryForObject("SELECT MAX(id) + 1000 FROM cars", Long.class);
        body = body.replaceAll("/cars/\\d+", "/cars/" + missingCarId);

        // 2.Act
        final MockHttpServletResponse response = create(RIDER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus(), response.getContentAsString());
    }

    @Test
    void testAPeriodOfAnotherCarUnderTheBookedCarIsABadRequest() throws Exception {
        // 1.Arrange — a period of a second car, over the same days, named under the path of the first one
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'NEW002', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        jdbcTemplate.update(
                "INSERT INTO car_availability (id, car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, check_in_time, check_out_time)"
                        + " SELECT 9002, c.id, a.start_date, a.end_date, a.created_at, a.updated_at, a.day_price,"
                        + " a.start_point_street, a.check_in_time, a.check_out_time"
                        + " FROM car_availability a, cars c WHERE a.id = 9001 AND c.plate = 'NEW002'");
        body = body.replace("/availabilities/9001", "/availabilities/9002");

        // 2.Act
        final MockHttpServletResponse response = create(RIDER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus(), response.getContentAsString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-999999999-01-01T00:00:00Z", "+999999999-12-31T23:59:59-18:00", "+999999999-12-31T23:00"})
    void testADateOutOfTheSupportedRangeIsAnInvalidDate(final String startDate) throws Exception {
        // 1.Arrange
        body = body.replaceFirst("\"startDate\":\"[^\"]*\"", "\"startDate\":\"" + startDate + "\"");

        // 2.Act
        final MockHttpServletResponse response = create(RIDER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus(), response.getContentAsString());
        assertEquals("reservation.rider.datesInvalidFormat",
                new ObjectMapper().readTree(response.getContentAsString()).path("code").asText());
    }

    private MockHttpServletResponse create(final String email) throws Exception {
        return api.post("/reservations", VndMediaType.RESERVATION_CREATE_V1_JSON, body,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(email, PASSWORD));
    }

    private static String wall(final LocalDate day, final LocalTime time) {
        return ZonedDateTime.of(day, time, AppTimezone.WALL_ZONE).toOffsetDateTime().toString();
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private long insertFile(final String uploaderEmail, final String name) {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at)"
                        + " VALUES (?, ?, 'application/pdf', ?, 3, ?)",
                idOf(uploaderEmail), name, new byte[] {1, 2, 3}, OffsetDateTime.now(ZoneOffset.UTC));
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM stored_files", Long.class);
    }

    private void insertAccount(final String email) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                email, passwordEncoder.encode(PASSWORD));
    }
}
