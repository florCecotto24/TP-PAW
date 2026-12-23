package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.stream.Stream;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;

/**
 * Every endpoint with a JSON body answers 400, never 500 or 403, when the body is the literal {@code null},
 * missing or {@code {}}, or when the street of an availability does not fit its column. The caller may do each operation, so only the body can fail it.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class MissingBodyHttpTest {

    private static final String OWNER_ADMIN = "owner@example.com";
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
        insertAccount(OWNER_ADMIN, "ADMIN");
        insertAccount(RIDER, "USER");
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Bodyless', FALSE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Null', FALSE, 'SEDAN' FROM car_brands WHERE name = 'Bodyless'");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain)"
                        + " SELECT id, 'NUL001', 'MANUAL', 'GASOLINE' FROM users WHERE email = ?",
                OWNER_ADMIN);
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, check_in_time, check_out_time)"
                        + " SELECT id, ?, ?, ?, ?, 100, 'Belgrano', TIME '10:00:00', TIME '18:00:00' FROM cars",
                LocalDate.now().plusMonths(1), LocalDate.now().plusMonths(1).plusDays(9),
                LocalDate.of(2026, 3, 1).atStartOfDay(), LocalDate.of(2026, 3, 1).atStartOfDay());
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " SELECT u.id, c.id, ?, ?, 'pending', ?, ? FROM users u, cars c WHERE u.email = ?",
                LocalDate.of(2026, 4, 1).atStartOfDay(), LocalDate.of(2026, 4, 3).atStartOfDay(),
                LocalDate.of(2026, 3, 1).atStartOfDay(), LocalDate.of(2026, 3, 1).atStartOfDay(), RIDER);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "reservations", "car_availability", "cars", "car_models", "car_brands", "users");
    }

    private static Stream<Arguments> operations() {
        return Stream.of(
                Arguments.of("POST", "/users", VndMediaType.USER_CREATE_V1_JSON, VndMediaType.USER_V1_JSON),
                Arguments.of("PATCH", "/users/{user}", VndMediaType.USER_PRIVATE_V1_JSON, VndMediaType.USER_PRIVATE_V1_JSON),
                Arguments.of("POST", "/users/{user}/favorites",
                        VndMediaType.FAVORITE_V1_JSON, VndMediaType.FAVORITE_V1_JSON),
                Arguments.of("POST", "/cars", VndMediaType.CAR_V1_JSON, VndMediaType.CAR_PRIVATE_V1_JSON),
                Arguments.of("PATCH", "/cars/{car}", VndMediaType.CAR_V1_JSON, VndMediaType.CAR_PRIVATE_V1_JSON),
                Arguments.of("POST", "/cars/{car}/availabilities",
                        VndMediaType.AVAILABILITY_V1_JSON, VndMediaType.AVAILABILITY_PRIVATE_V1_JSON),
                Arguments.of("PATCH", "/cars/{car}/availabilities/{availability}",
                        VndMediaType.AVAILABILITY_V1_JSON, VndMediaType.AVAILABILITY_PRIVATE_V1_JSON),
                Arguments.of("POST", "/reservations",
                        VndMediaType.RESERVATION_CREATE_V1_JSON, VndMediaType.RESERVATION_V1_JSON),
                Arguments.of("PATCH", "/reservations/{reservation}",
                        VndMediaType.RESERVATION_V1_JSON, VndMediaType.RESERVATION_V1_JSON),
                Arguments.of("PATCH", "/reservations/{reservation}/messages/1",
                        VndMediaType.MESSAGE_V1_JSON, VndMediaType.MESSAGE_V1_JSON),
                Arguments.of("POST", "/brands", VndMediaType.BRAND_V1_JSON, VndMediaType.BRAND_V1_JSON),
                Arguments.of("PATCH", "/brands/{brand}", VndMediaType.BRAND_V1_JSON, VndMediaType.BRAND_V1_JSON),
                Arguments.of("POST", "/brands/{brand}/models",
                        VndMediaType.MODEL_V1_JSON, VndMediaType.MODEL_V1_JSON),
                Arguments.of("PATCH", "/brands/{brand}/models/{model}",
                        VndMediaType.MODEL_V1_JSON, VndMediaType.MODEL_V1_JSON));
    }

    @ParameterizedTest
    @MethodSource("operations")
    void testANullBodyIsABadRequestOnTheBody(
            final String method, final String path, final String contentType, final String accept) throws Exception {
        // 1.Arrange — the rows of setUp

        // 2.Act
        final MockHttpServletResponse response = send(method, path, contentType, accept, "null");

        // 3.Assert
        assertBodyRejected(response);
    }

    @ParameterizedTest
    @MethodSource("operations")
    void testAnEmptyBodyIsABadRequestOnTheBody(
            final String method, final String path, final String contentType, final String accept) throws Exception {
        // 1.Arrange — the rows of setUp

        // 2.Act
        final MockHttpServletResponse response = send(method, path, contentType, accept, "");

        // 3.Assert
        assertBodyRejected(response);
    }

    @ParameterizedTest
    @MethodSource("operations")
    void testAnEmptyObjectIsABadRequest(
            final String method, final String path, final String contentType, final String accept) throws Exception {
        // 1.Arrange — the rows of setUp

        // 2.Act
        final MockHttpServletResponse response = send(method, path, contentType, accept, "{}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testAStreetLongerThanItsColumnIsRejectedOnItsField() throws Exception {
        // 1.Arrange
        final String body = "{\"neighborhoodUri\": \"/neighborhoods/1\", \"startPointStreet\": \""
                + "x".repeat(51) + "\"}";

        // 2.Act
        final MockHttpServletResponse response = send("PATCH", "/cars/{car}/availabilities/{availability}",
                VndMediaType.AVAILABILITY_V1_JSON, VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentAsString(StandardCharsets.UTF_8).contains("\"field\":\"startPointStreet\""));
    }

    private static void assertBodyRejected(final MockHttpServletResponse response) throws Exception {
        final String answer = response.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus(), answer);
        assertTrue(response.getContentType().startsWith(ValidationErrorDto.mediaType()), response.getContentType());
        assertTrue(answer.contains("\"field\":\"body\""), answer);
    }

    private MockHttpServletResponse send(
            final String method,
            final String path,
            final String contentType,
            final String accept,
            final String body) throws Exception {
        final String uri = path
                .replace("{user}", id("SELECT MIN(id) FROM users WHERE user_role = 'ADMIN'"))
                .replace("{car}", id("SELECT id FROM cars"))
                .replace("{availability}", id("SELECT id FROM car_availability"))
                .replace("{reservation}", id("SELECT id FROM reservations"))
                .replace("{brand}", id("SELECT id FROM car_brands"))
                .replace("{model}", id("SELECT id FROM car_models"));
        final String session = ApiHttpClient.basic(OWNER_ADMIN, PASSWORD);
        return "POST".equals(method)
                ? api.post(uri, contentType, body, accept, session)
                : api.patch(uri, contentType, body, accept, session);
    }

    private String id(final String query) {
        return String.valueOf(jdbcTemplate.queryForObject(query, Long.class));
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
