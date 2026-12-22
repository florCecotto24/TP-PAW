package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * Every operation that only the owner of a car, or an admin, may do on it and on its sub-resources, through the
 * real filters down to an in-memory database: 401 without a session, 403 for whoever can see the car and 404 for
 * whoever cannot.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarOwnershipHttpTest {

    private static final String OWNER = "ownership-owner@example.com";
    private static final String STRANGER = "ownership-stranger@example.com";
    private static final String RIDER = "ownership-rider@example.com";
    private static final String ADMIN = "ownership-admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PLATE = "OWN001";
    private static final long CHILD_ID = 9301;
    private static final long INSURANCE_ID = 9302;
    private static final long MISSING_CAR = 999_999;
    private static final String MULTIPART = "multipart/form-data; boundary=ownership";
    private static final String CLIP = "--ownership\r\n"
            + "Content-Disposition: form-data; name=\"file\"; filename=\"clip.mp4\"\r\n"
            + "Content-Type: video/mp4\r\n\r\n"
            + "\0\0\0\u0018ftypisom\r\n--ownership--\r\n";

    /** The operations, each with the status it answers when it goes through. */
    private enum Operation {
        EDIT_CAR("PATCH", "", VndMediaType.CAR_V1_JSON, "{\"description\": \"Changed\"}",
                VndMediaType.CAR_PRIVATE_V1_JSON, HttpServletResponse.SC_OK),
        DELETE_CAR("DELETE", "", null, null, null, HttpServletResponse.SC_NO_CONTENT),
        ADD_PICTURE("POST", "/pictures", MULTIPART, CLIP, VndMediaType.PICTURE_V1_JSON,
                HttpServletResponse.SC_CREATED),
        DELETE_PICTURE("DELETE", "/pictures/" + CHILD_ID, null, null, null, HttpServletResponse.SC_NO_CONTENT),
        ADD_AVAILABILITY("POST", "/availabilities", VndMediaType.AVAILABILITY_V1_JSON,
                "{\"kind\": \"withdrawn\", \"startDate\": \"" + firstDay() + "\", \"endDate\": \"" + firstDay() + "\"}",
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, HttpServletResponse.SC_CREATED),
        EDIT_AVAILABILITY("PATCH", "/availabilities/" + CHILD_ID, VndMediaType.AVAILABILITY_V1_JSON,
                "{\"dayPrice\": 150}", VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, HttpServletResponse.SC_OK),
        DELETE_AVAILABILITY("DELETE", "/availabilities/" + CHILD_ID, null, null, null,
                HttpServletResponse.SC_NO_CONTENT),
        READ_INSURANCE("GET", "/insurance", null, null, null, HttpServletResponse.SC_OK),
        REPLACE_INSURANCE("PUT", "/insurance", "application/pdf", "%PDF-1.4 new", null,
                HttpServletResponse.SC_NO_CONTENT),
        DELETE_INSURANCE("DELETE", "/insurance", null, null, null, HttpServletResponse.SC_NO_CONTENT);

        private final String verb;
        private final String subPath;
        private final String contentType;
        private final String body;
        private final String accept;
        private final int success;

        Operation(final String verb, final String subPath, final String contentType, final String body,
                final String accept, final int success) {
            this.verb = verb;
            this.subPath = subPath;
            this.contentType = contentType;
            this.body = body;
            this.accept = accept;
            this.success = success;
        }
    }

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
        jdbcTemplate.update("UPDATE users SET cbu = '2850590940090418135201' WHERE email = ?", OWNER);
        insertFile(CHILD_ID, "video/mp4");
        insertFile(INSURANCE_ID, "application/pdf");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, insurance_file_id)"
                        + " VALUES (?, ?, 'MANUAL', 'GASOLINE', ?)",
                idOf(OWNER), PLATE, INSURANCE_ID);
        jdbcTemplate.update(
                "INSERT INTO car_pictures (id, car_id, stored_file_id, display_order, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                CHILD_ID, carId(), CHILD_ID);
        jdbcTemplate.update(
                "INSERT INTO car_availability (id, car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, start_point_number, neighborhood_id, check_in_time, check_out_time,"
                        + " kind) SELECT ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 100, 'Av. Corrientes',"
                        + " '1234', MIN(id), TIME '10:00:00', TIME '20:00:00', 'offered' FROM neighborhoods",
                CHILD_ID, carId(), firstDay(), firstDay().plusDays(9));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate,
                "reservations", "car_availability", "car_pictures", "cars", "stored_files", "users");
    }

    @ParameterizedTest
    @EnumSource
    void testTheOwnerMayDoIt(final Operation operation) throws Exception {
        // 1.Arrange — the owner's active car

        // 2.Act
        final MockHttpServletResponse response = send(operation, carId(), OWNER);

        // 3.Assert
        assertEquals(operation.success, response.getStatus(), response.getContentAsString());
    }

    @ParameterizedTest
    @EnumSource
    void testWithoutASessionItIsUnauthorized(final Operation operation) throws Exception {
        // 1.Arrange
        final List<Map<String, Object>> before = rows();

        // 2.Act
        final MockHttpServletResponse response = send(operation, carId(), null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals(before, rows());
    }

    @ParameterizedTest
    @EnumSource
    void testAnotherUserWhoSeesTheCarIsForbidden(final Operation operation) throws Exception {
        // 1.Arrange — an active car, which everyone sees
        final List<Map<String, Object>> before = rows();

        // 2.Act
        final MockHttpServletResponse response = send(operation, carId(), STRANGER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(before, rows());
    }

    @ParameterizedTest
    @EnumSource
    void testAnotherUserWhoDoesNotSeeTheCarGetsNotFound(final Operation operation) throws Exception {
        // 1.Arrange
        pauseTheCar();
        final List<Map<String, Object>> before = rows();

        // 2.Act
        final MockHttpServletResponse response = send(operation, carId(), STRANGER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(before, rows());
    }

    @ParameterizedTest
    @EnumSource
    void testARiderOfAPausedCarSeesItAndIsForbidden(final Operation operation) throws Exception {
        // 1.Arrange
        pauseTheCar();
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " VALUES (?, ?, TIMESTAMP '2024-03-01 10:00:00', TIMESTAMP '2024-03-03 10:00:00',"
                        + " 'finished', NOW(), NOW())",
                idOf(RIDER), carId());

        // 2.Act
        final MockHttpServletResponse response = send(operation, carId(), RIDER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @ParameterizedTest
    @EnumSource(names = {"EDIT_CAR", "READ_INSURANCE"})
    void testAnAdminMayEditTheCarAndReadItsInsurance(final Operation operation) throws Exception {
        // 1.Arrange — another owner's active car

        // 2.Act
        final MockHttpServletResponse response = send(operation, carId(), ADMIN);

        // 3.Assert
        assertEquals(operation.success, response.getStatus());
    }

    @ParameterizedTest
    @EnumSource(mode = EnumSource.Mode.EXCLUDE, names = {"EDIT_CAR", "READ_INSURANCE"})
    void testAnAdminIsForbiddenWhatOnlyTheOwnerMayDo(final Operation operation) throws Exception {
        // 1.Arrange — a car an admin sees even when it is not public
        pauseTheCar();
        final List<Map<String, Object>> before = rows();

        // 2.Act
        final MockHttpServletResponse response = send(operation, carId(), ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(before, rows());
    }

    @ParameterizedTest
    @EnumSource
    void testACarThatDoesNotExistIsNotFound(final Operation operation) throws Exception {
        // 1.Arrange — no car has that id

        // 2.Act
        final MockHttpServletResponse response = send(operation, MISSING_CAR, OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    private MockHttpServletResponse send(final Operation operation, final long carId, final String signedInAs)
            throws Exception {
        return api.send(operation.verb, "/cars/" + carId + operation.subPath, operation.contentType, operation.body,
                operation.accept, signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD));
    }

    /** The car with its gallery and its periods, as the database has them. */
    private List<Map<String, Object>> rows() {
        return Stream.of("cars", "car_pictures", "car_availability")
                .flatMap(table -> jdbcTemplate.queryForList("SELECT * FROM " + table + " ORDER BY id").stream())
                .toList();
    }

    private void pauseTheCar() {
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE plate = ?", PLATE);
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

    private void insertFile(final long fileId, final String contentType) {
        jdbcTemplate.update(
                "INSERT INTO stored_files (id, uploader_user_id, file_name, content_type, byte_array, size_bytes,"
                        + " created_at) VALUES (?, ?, 'file', ?, ?, 3, CURRENT_TIMESTAMP)",
                fileId, idOf(OWNER), contentType, new byte[] {4, 5, 6});
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
