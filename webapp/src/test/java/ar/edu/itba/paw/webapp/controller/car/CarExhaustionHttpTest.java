package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import ar.edu.itba.paw.services.car.CarExhaustionService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** A car that runs out of bookable days, and gets some back, down to an in-memory database. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarExhaustionHttpTest {

    private static final String OWNER = "exhaustion-owner@example.com";
    private static final String ADMIN = "exhaustion-admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PLATE = "EXH001";
    private static final LocalDate TODAY = LocalDate.now(AppTimezone.WALL_ZONE);

    @Autowired
    private DataSource dataSource;
    @Autowired
    private CarExhaustionService carExhaustionService;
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
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role,"
                        + " cbu) VALUES (?, 'Test', 'Owner', ?, TRUE, DATE '2024-01-01', 'USER', ?)",
                OWNER, passwordEncoder.encode(PASSWORD), "0".repeat(22));
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at)"
                        + " SELECT id, 'document.pdf', 'application/pdf', ?, 1, CURRENT_TIMESTAMP FROM users",
                new byte[] {1});
        jdbcTemplate.update("UPDATE users SET identity_file_id = (SELECT MAX(id) FROM stored_files)");
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Fiat', TRUE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Cronos', TRUE, 'SEDAN' FROM car_brands");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, insurance_file_id, model_id)"
                        + " SELECT u.id, ?, 'MANUAL', 'GASOLINE', u.identity_file_id, m.id FROM users u, car_models m",
                PLATE);
        jdbcTemplate.update(
                "INSERT INTO images (image_name, content_type, byte_array) VALUES ('photo', 'image/png', ?)",
                new byte[] {1});
        jdbcTemplate.update(
                "INSERT INTO car_pictures (car_id, image_id, display_order, created_at, updated_at)"
                        + " SELECT c.id, i.id, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP FROM cars c, images i");
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Admin', ?, TRUE, DATE '2024-01-01', 'ADMIN')",
                ADMIN, passwordEncoder.encode(PASSWORD));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "car_availability", "car_pictures", "images", "cars",
                "car_models", "car_brands", "stored_files", "users");
    }

    @Test
    void testAPeriodWithBookableDaysPublishesAnUnavailableCarAgain() throws Exception {
        // 1.Arrange
        givenStatus("unavailable");

        // 2.Act
        final MockHttpServletResponse response = postPeriod(TODAY.plusDays(20), TODAY.plusDays(30));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals("active", status());
    }

    @Test
    void testAPeriodOfAnUnavailableCarWithoutInsuranceLeavesItLackingDocuments() throws Exception {
        // 1.Arrange
        givenStatus("unavailable");
        jdbcTemplate.update("UPDATE cars SET insurance_file_id = NULL");

        // 2.Act
        final MockHttpServletResponse response = postPeriod(TODAY.plusDays(20), TODAY.plusDays(30));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals("lack_doc", status());
    }

    @Test
    void testAPeriodOfAPausedCarLeavesItPaused() throws Exception {
        // 1.Arrange
        givenStatus("paused");

        // 2.Act
        final MockHttpServletResponse response = postPeriod(TODAY.plusDays(20), TODAY.plusDays(30));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals("paused", status());
    }

    @Test
    void testExtendingAPeriodThatIsOverPublishesAnUnavailableCarAgain() throws Exception {
        // 1.Arrange
        givenStatus("unavailable");
        final long periodId = insertPeriod(TODAY.minusDays(10), TODAY.minusDays(1));

        // 2.Act
        final MockHttpServletResponse response =
                patchPeriod(periodId, "{\"endDate\": \"" + TODAY.plusDays(30) + "\"}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("active", status());
    }

    @Test
    void testAnEditThatLeavesNoBookableDayKeepsTheCarUnavailable() throws Exception {
        // 1.Arrange - today is inside the pickup lead time
        givenStatus("unavailable");
        final long periodId = insertPeriod(TODAY.minusDays(10), TODAY.minusDays(1));

        // 2.Act
        final MockHttpServletResponse response = patchPeriod(periodId, "{\"endDate\": \"" + TODAY + "\"}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("unavailable", status());
    }

    @Test
    void testTheSweepTakesAwayACarWhosePeriodsAreOver() {
        // 1.Arrange
        givenStatus("active");
        insertPeriod(TODAY.minusDays(10), TODAY.minusDays(1));

        // 2.Act
        carExhaustionService.refreshExhaustedCars(Instant.now());

        // 3.Assert
        assertEquals("unavailable", status());
    }

    @Test
    void testTheSweepBringsBackAnUnavailableCarWithBookableDays() {
        // 1.Arrange - for example, the reservation that held its last days was cancelled
        givenStatus("unavailable");
        insertPeriod(TODAY.plusDays(20), TODAY.plusDays(30));

        // 2.Act
        carExhaustionService.refreshExhaustedCars(Instant.now());

        // 3.Assert
        assertEquals("active", status());
    }

    @Test
    void testTheSweepTakesAwayACarWhoseModelIsPending() {
        // 1.Arrange
        givenStatus("active");
        insertPeriod(TODAY.plusDays(20), TODAY.plusDays(30));
        jdbcTemplate.update("UPDATE car_models SET validated = FALSE");

        // 2.Act
        carExhaustionService.refreshExhaustedCars(Instant.now());

        // 3.Assert
        assertEquals("unavailable", status());
    }

    @ParameterizedTest
    @CsvSource({"20, active", "-30, unavailable"})
    void testApprovingTheModelPublishesTheUnavailableCarIfItHasBookableDays(final int firstDay, final String expected)
            throws Exception {
        // 1.Arrange
        givenStatus("unavailable");
        insertPeriod(TODAY.plusDays(firstDay), TODAY.plusDays(firstDay + 10));
        jdbcTemplate.update("UPDATE car_models SET validated = FALSE");
        jdbcTemplate.update("UPDATE users SET user_role = 'ADMIN'");
        final long modelId = jdbcTemplate.queryForObject("SELECT id FROM car_models", Long.class);
        final long brandId = jdbcTemplate.queryForObject("SELECT brand_id FROM car_models", Long.class);

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/brands/" + brandId + "/models/" + modelId, VndMediaType.MODEL_V1_JSON, "{\"validated\": true}",
                VndMediaType.MODEL_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(expected, status());
    }

    @ParameterizedTest
    @ValueSource(ints = {-30, 20})
    void testTheSweepNeverTouchesACarItsOwnerPaused(final int firstDay) {
        // 1.Arrange - without bookable days, and with them
        givenStatus("paused");
        insertPeriod(TODAY.plusDays(firstDay), TODAY.plusDays(firstDay + 10));

        // 2.Act
        carExhaustionService.refreshExhaustedCars(Instant.now());

        // 3.Assert
        assertEquals("paused", status());
    }

    @ParameterizedTest
    @CsvSource({"unavailable, 20, active", "unavailable, -30, unavailable", "paused, 20, paused"})
    void testReleasingAnAdminPausePublishesOnlyAnUnavailableCarWithBookableDays(
            final String interrupted, final int firstDay, final String expected) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'admin_paused', status_before_admin_pause = ?", interrupted);
        insertPeriod(TODAY.plusDays(firstDay), TODAY.plusDays(firstDay + 10));

        // 2.Act
        final MockHttpServletResponse response = releaseAdminPause();

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(expected, new ObjectMapper().readTree(response.getContentAsString()).get("status").asText());
        assertEquals(expected, status());
    }

    private MockHttpServletResponse releaseAdminPause() throws Exception {
        return api.patch(
                "/cars/" + carId(),
                VndMediaType.CAR_V1_JSON,
                "{\"status\": \"active\"}",
                VndMediaType.CAR_PRIVATE_V1_JSON,
                ApiHttpClient.basic(ADMIN, PASSWORD));
    }

    private MockHttpServletResponse postPeriod(final LocalDate from, final LocalDate to) throws Exception {
        return api.post(
                "/cars/" + carId() + "/availabilities",
                VndMediaType.AVAILABILITY_V1_JSON,
                "{\"startDate\": \"" + from + "\", \"endDate\": \"" + to + "\", \"dayPrice\": 100,"
                        + " \"startPointStreet\": \"Av. Corrientes\", \"neighborhoodUri\": \"/neighborhoods/"
                        + neighborhoodId() + "\", \"checkInTime\": \"10:00\", \"checkOutTime\": \"20:00\"}",
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private MockHttpServletResponse patchPeriod(final long periodId, final String body) throws Exception {
        return api.patch(
                "/cars/" + carId() + "/availabilities/" + periodId,
                VndMediaType.AVAILABILITY_V1_JSON,
                body,
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private long insertPeriod(final LocalDate from, final LocalDate to) {
        jdbcTemplate.update(
                "INSERT INTO car_availability (id, car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, neighborhood_id, check_in_time, check_out_time, kind)"
                        + " VALUES (NEXT VALUE FOR car_availability_id_seq, ?, ?, ?, NOW(), NOW(), 100, 'Av. Corrientes',"
                        + " ?, TIME '10:00:00', TIME '20:00:00', 'offered')",
                carId(), Date.valueOf(from), Date.valueOf(to), neighborhoodId());
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM car_availability", Long.class);
    }

    private long neighborhoodId() {
        return jdbcTemplate.queryForObject("SELECT MIN(id) FROM neighborhoods", Long.class);
    }

    private void givenStatus(final String status) {
        jdbcTemplate.update("UPDATE cars SET status = ?", status);
    }

    private String status() {
        return jdbcTemplate.queryForObject("SELECT status FROM cars", String.class);
    }

    private long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars", Long.class);
    }
}
