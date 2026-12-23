package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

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

import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** The car, its users and the requests that the tests of its availability share. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
abstract class CarAvailabilityHttpTestSupport {

    static final String OWNER = "availability-owner@example.com";
    static final String OTHER_USER = "availability-other@example.com";
    static final String PASSWORD = "secret-pass-12";
    static final String PLATE = "AVL001";
    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    DataSource dataSource;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    WebApplicationContext applicationContext;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    Filter springSecurityFilterChain;
    @Autowired
    @Qualifier("rydenLocaleFilter")
    Filter rydenLocaleFilter;

    JdbcTemplate jdbcTemplate;
    ApiHttpClient api;
    YearMonth month;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        for (final String email : new String[] {OWNER, OTHER_USER}) {
            jdbcTemplate.update(
                    "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since,"
                            + " user_role) VALUES (?, 'Test', 'User', ?, TRUE, DATE '2024-01-01', 'USER')",
                    email, passwordEncoder.encode(PASSWORD));
        }
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Fiat', TRUE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Cronos', TRUE, 'SEDAN' FROM car_brands");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, model_id)"
                        + " SELECT ?, ?, 'MANUAL', 'GASOLINE', id FROM car_models",
                idOf(OWNER), PLATE);
        month = YearMonth.now(AppTimezone.WALL_ZONE).plusMonths(2);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "reservations_availabilities", "reservations", "stored_files", "car_availability", "cars", "car_models",
                "car_brands", "users");
    }

    String availabilityPath(final long periodId) {
        return "/cars/" + carId() + "/availabilities/" + periodId;
    }

    MockHttpServletResponse delete(final String path) throws Exception {
        return api.delete(path, VndMediaType.AVAILABILITY_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    MockHttpServletResponse postAvailability(final String body) throws Exception {
        return api.post("/cars/" + carId() + "/availabilities", VndMediaType.AVAILABILITY_V1_JSON, body,
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    /** The path the test client takes, out of an absolute URN. */
    static String pathOf(final String uri) {
        return uri.substring(uri.indexOf("/cars/"));
    }

    MockHttpServletResponse segments(final String query, final String authorization) throws Exception {
        return api.get("/cars/" + carId() + "/bookable-segments", VndMediaType.BOOKABLE_SEGMENT_LIST_V1_JSON,
                authorization, request -> request.setQueryString(query));
    }

    /** The segments of the answer as {@code firstDay-lastDay} of the month. */
    static List<String> days(final MockHttpServletResponse response) throws Exception {
        final List<String> days = new ArrayList<>();
        for (final JsonNode segment : JSON.readTree(response.getContentAsString())) {
            days.add(LocalDate.parse(segment.get("from").asText()).getDayOfMonth()
                    + "-" + LocalDate.parse(segment.get("to").asText()).getDayOfMonth());
        }
        return days;
    }

    JsonNode getReservation(final String path) throws Exception {
        final MockHttpServletResponse response =
                api.get(path, VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(OTHER_USER, PASSWORD));
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        return JSON.readTree(response.getContentAsString());
    }

    /** A reservation of days {@code fromDay} to {@code toDay} priced with {@code periodId}; returns its path. */
    String reserve(final long periodId, final int fromDay, final int toDay, final String status) {
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                idOf(OTHER_USER), carId(),
                Timestamp.from(month.atDay(fromDay).atTime(10, 0).atZone(AppTimezone.WALL_ZONE).toInstant()),
                Timestamp.from(month.atDay(toDay).atTime(18, 0).atZone(AppTimezone.WALL_ZONE).toInstant()),
                status);
        jdbcTemplate.update(
                "INSERT INTO reservations_availabilities (reservation_id, availability_id)"
                        + " SELECT MAX(id), ? FROM reservations", periodId);
        return "/reservations/" + jdbcTemplate.queryForObject("SELECT MAX(id) FROM reservations", Long.class);
    }

    MockHttpServletResponse list(final String query) throws Exception {
        return api.get("/cars/" + carId() + "/availabilities", VndMediaType.AVAILABILITY_LIST_V1_JSON,
                null, request -> request.setQueryString(query));
    }

    /** A period of {@code month} without neighborhood, created {@code minutesLater} minutes after the first one. */
    long insertPeriod(final int fromDay, final int toDay, final int minutesLater) {
        return insertPeriod(fromDay, toDay, minutesLater, null);
    }

    /** A period of {@code month}, created {@code minutesLater} minutes after the first one (newer wins). */
    long insertPeriod(final int fromDay, final int toDay, final int minutesLater, final Long neighborhoodId) {
        final LocalDate from = month.atDay(fromDay);
        final LocalDate to = month.atDay(toDay);
        final Timestamp createdAt = Timestamp.from(
                OffsetDateTime.of(2024, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC).plusMinutes(minutesLater).toInstant());
        jdbcTemplate.update(
                // The id comes from the sequence Hibernate uses, as the column default does in PostgreSQL.
                "INSERT INTO car_availability (id, car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, start_point_number, neighborhood_id, check_in_time, check_out_time, kind)"
                        + " VALUES (NEXT VALUE FOR car_availability_id_seq, ?, ?, ?, ?, ?, 100, 'Av. Corrientes', '1234', ?,"
                        + " TIME '10:00:00',"
                        + " TIME '20:00:00', 'offered')",
                carId(), Date.valueOf(from), Date.valueOf(to), createdAt, createdAt, neighborhoodId);
        return jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM car_availability WHERE car_id = ?", Long.class, carId());
    }

    long neighborhoodId() {
        return jdbcTemplate.queryForObject("SELECT MIN(id) FROM neighborhoods", Long.class);
    }

    long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, PLATE);
    }

    long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }
}
