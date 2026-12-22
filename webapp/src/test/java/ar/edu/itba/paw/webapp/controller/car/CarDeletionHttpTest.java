package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.ArrayList;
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

import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * {@code DELETE /cars/{id}} through the real filters down to an in-memory database: once deleted, the car and its
 * sub-resources only exist for its owner, the admins and whoever had a reservation of it.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarDeletionHttpTest {

    private static final String OWNER = "deletion-owner@example.com";
    private static final String STRANGER = "deletion-stranger@example.com";
    private static final String RIDER = "deletion-rider@example.com";
    private static final String ADMIN = "deletion-admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PLATE = "DEL001";
    private static final long CHILD_ID = 9401;
    private static final int OK = HttpServletResponse.SC_OK;
    private static final int NO_CONTENT = HttpServletResponse.SC_NO_CONTENT;
    private static final int NOT_FOUND = HttpServletResponse.SC_NOT_FOUND;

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
        insertAccount(OWNER, "USER");
        insertAccount(STRANGER, "USER");
        insertAccount(RIDER, "USER");
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, ?, 'MANUAL', 'GASOLINE')",
                idOf(OWNER), PLATE);
        jdbcTemplate.update(
                "INSERT INTO stored_files (id, uploader_user_id, file_name, content_type, byte_array, size_bytes,"
                        + " created_at) VALUES (?, ?, 'clip.mp4', 'video/mp4', ?, 3, CURRENT_TIMESTAMP)",
                CHILD_ID, idOf(OWNER), new byte[] {4, 5, 6});
        jdbcTemplate.update(
                "INSERT INTO car_pictures (id, car_id, stored_file_id, display_order, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                CHILD_ID, carId(), CHILD_ID);
        jdbcTemplate.update(
                "INSERT INTO car_availability (id, car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, check_in_time, check_out_time, kind)"
                        + " VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 100, 'Av. Corrientes',"
                        + " TIME '10:00:00', TIME '20:00:00', 'offered')",
                CHILD_ID, carId(), firstDay(), firstDay().plusDays(9));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate,
                "reservations", "car_availability", "car_pictures", "cars", "stored_files", "users");
    }

    @Test
    void testTheOwnerDeletesTheCar() throws Exception {
        // 1.Arrange — an active car whose only reservation already finished
        reserve("finished");

        // 2.Act
        final MockHttpServletResponse response = delete();

        // 3.Assert
        assertEquals(NO_CONTENT, response.getStatus());
        assertEquals("deactivated", statusOfTheCar());
    }

    @Test
    void testDeletingItAgainIsNotFound() throws Exception {
        // 1.Arrange
        givenTheCarIsDeleted();

        // 2.Act
        final MockHttpServletResponse response = delete();

        // 3.Assert
        assertEquals(NOT_FOUND, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "accepted", "started"})
    void testACarWithAnActiveReservationIsAConflict(final String status) throws Exception {
        // 1.Arrange
        reserve(status);

        // 2.Act
        final MockHttpServletResponse response = delete();

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("active", statusOfTheCar());
    }

    @Test
    void testADeletedCarDoesNotExistWithoutASession() throws Exception {
        // 1.Arrange
        givenTheCarIsDeleted();

        // 2.Act
        final List<Integer> statuses = readEverythingAs(null);

        // 3.Assert
        assertEquals(List.of(NOT_FOUND, NOT_FOUND, NOT_FOUND, NOT_FOUND, NOT_FOUND, NOT_FOUND), statuses);
    }

    @Test
    void testADeletedCarDoesNotExistForAnotherUser() throws Exception {
        // 1.Arrange
        givenTheCarIsDeleted();

        // 2.Act
        final List<Integer> statuses = readEverythingAs(STRANGER);

        // 3.Assert
        assertEquals(List.of(NOT_FOUND, NOT_FOUND, NOT_FOUND, NOT_FOUND, NOT_FOUND, NOT_FOUND), statuses);
    }

    @ParameterizedTest
    @ValueSource(strings = {OWNER, ADMIN, RIDER})
    void testItsOwnerAnAdminAndItsRiderStillSeeADeletedCar(final String signedInAs) throws Exception {
        // 1.Arrange
        reserve("finished");
        givenTheCarIsDeleted();

        // 2.Act
        final List<Integer> statuses = readEverythingAs(signedInAs);

        // 3.Assert — nobody can book it, so it has no bookable segments
        assertEquals(List.of(OK, OK, OK, OK, OK, NO_CONTENT), statuses);
    }

    /** The statuses of the car, its gallery, a picture, its periods, a period and its bookable segments. */
    private List<Integer> readEverythingAs(final String signedInAs) throws Exception {
        final List<Integer> statuses = new ArrayList<>();
        for (final String path : List.of("", "/pictures", "/pictures/" + CHILD_ID,
                "/availabilities", "/availabilities/" + CHILD_ID, "/bookable-segments")) {
            statuses.add(api.get("/cars/" + carId() + path, null, authorization(signedInAs)).getStatus());
        }
        return statuses;
    }

    private MockHttpServletResponse delete() throws Exception {
        return api.delete("/cars/" + carId(), null, authorization(OWNER));
    }

    private static String authorization(final String signedInAs) {
        return signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD);
    }

    private void givenTheCarIsDeleted() {
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated' WHERE plate = ?", PLATE);
    }

    private String statusOfTheCar() {
        return jdbcTemplate.queryForObject("SELECT status FROM cars WHERE plate = ?", String.class, PLATE);
    }

    private void reserve(final String status) {
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                idOf(RIDER), carId(), firstDay(), firstDay().plusDays(2), status);
    }

    private static LocalDate firstDay() {
        return LocalDate.now(AppTimezone.WALL_ZONE).plusMonths(2).withDayOfMonth(1);
    }

    private long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, PLATE);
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
