package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.CarPatchCommand;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * {@code PATCH /cars/{id}} through the real filters down to an in-memory database: the whole body is applied
 * or none of it. The form already stops an invalid minimum, so one test calls the service itself to see its
 * transaction roll back a status change it had already made.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarPatchHttpTest {

    private static final String OWNER = "owner@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PLATE = "PAT001";
    private static final String DOCUMENT = "document.pdf";
    private static final long BRAND_ID = 9001;
    private static final String CHOOSE_MODEL =
            "{\"modelUri\": \"/brands/" + BRAND_ID + "/models/" + BRAND_ID + "\"}";

    @Autowired
    private DataSource dataSource;
    @Autowired
    private CarService carService;
    @Autowired
    private UserService userService;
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
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, description)"
                        + " VALUES (?, ?, 'MANUAL', 'GASOLINE', 'Original')",
                idOf(OWNER), PLATE);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate,
                "car_pictures", "images", "cars", "car_models", "car_brands", "stored_files", "users");
    }

    @ParameterizedTest
    @ValueSource(ints = {-5, 0, 366})
    void testAnInvalidMinimumIsABadRequestAndLeavesTheStatus(final int days) throws Exception {
        // 1.Arrange — the owner's active car

        // 2.Act
        final MockHttpServletResponse response =
                patch("{\"status\": \"paused\", \"minimumRentalDays\": " + days + "}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("active", carColumn("status"));
        assertEquals("1", carColumn("minimum_rental_days"));
    }

    @Test
    void testAMinimumTheServiceRejectsRollsBackTheStatusItChanged() {
        // 1.Arrange
        final CarPatchCommand patch = CarPatchCommand.builder()
                .status(Car.Status.PAUSED)
                .description("Updated")
                .minimumRentalDays(-5)
                .build();

        // 2.Act
        assertThrows(CarValidationException.class, () -> carService.patchCar(carId(), patch, idOf(OWNER)));

        // 3.Assert
        assertEquals("active", carColumn("status"));
        assertEquals("Original", carColumn("description"));
    }

    @Test
    void testTheOwnerChangesStatusDescriptionAndMinimumTogether() throws Exception {
        // 1.Arrange — the owner's active car

        // 2.Act
        final MockHttpServletResponse response = patch(
                "{\"status\": \"paused\", \"description\": \"Updated\", \"minimumRentalDays\": 3}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("paused", carColumn("status"));
        assertEquals("Updated", carColumn("description"));
        assertEquals("3", carColumn("minimum_rental_days"));
        final JsonNode car = new ObjectMapper().readTree(response.getContentAsString());
        assertEquals("paused", car.get("status").asText());
        assertEquals("Updated", car.get("description").asText());
        assertEquals(3, car.get("minimumRentalDays").asInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"active", "paused", "lack_doc", "unavailable"})
    void testRepeatingTheCurrentStatusAppliesTheOtherFields(final String current) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = ?", current);

        // 2.Act
        final MockHttpServletResponse response =
                patch("{\"status\": \"" + current + "\", \"description\": \"Updated\"}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(current, carColumn("status"));
        assertEquals("Updated", carColumn("description"));
    }

    @Test
    void testAStatusThatOnlyTheServerSetsIsAConflict() throws Exception {
        // 1.Arrange — the owner's active car

        // 2.Act
        final MockHttpServletResponse response = patch("{\"status\": \"unavailable\"}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("active", carColumn("status"));
    }

    @Test
    void testANullFieldKeepsItsValue() throws Exception {
        // 1.Arrange — the owner's active car

        // 2.Act
        final MockHttpServletResponse response =
                patch("{\"description\": null, \"minimumRentalDays\": 3}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("Original", carColumn("description"));
    }

    @Test
    void testAnAdminEditsTheDescriptionOfAnotherOwnersCar() throws Exception {
        // 1.Arrange — the owner's active car

        // 2.Act
        final MockHttpServletResponse response = patch("{\"description\": \"Moderated\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("Moderated", carColumn("description"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"paused", "active", "deactivated"})
    void testAnAdminMayNotDoTheOwnersStatusChangesAndChangesNothing(final String target) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'paused'");

        // 2.Act
        final MockHttpServletResponse response =
                patch("{\"status\": \"" + target + "\", \"description\": \"Moderated\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals("paused", carColumn("status"));
        assertEquals("Original", carColumn("description"));
    }

    @Test
    void testAnAdminPauseKeepsTheStatusItInterrupted() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'paused'");

        // 2.Act
        final MockHttpServletResponse response = patch("{\"status\": \"admin_paused\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("admin_paused", carColumn("status"));
        assertEquals("paused", carColumn("status_before_admin_pause"));
    }

    @Test
    void testACarItsOwnerPausedIsStillPausedAfterAnAdminReleasesIt() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'admin_paused', status_before_admin_pause = 'paused'");

        // 2.Act
        final MockHttpServletResponse response = patch("{\"status\": \"active\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("paused", carColumn("status"));
    }

    @ParameterizedTest
    @CsvSource({"active, admin_paused", "admin_paused, active"})
    void testAnOwnerNeitherPutsNorReleasesAnAdminPause(final String current, final String target) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = ?", current);

        // 2.Act
        final MockHttpServletResponse response = patch("{\"status\": \"" + target + "\"}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertTrue(response.getContentAsString().contains("car.statusTransition.forbidden"));
        assertEquals(current, carColumn("status"));
    }

    @Test
    void testAnAdminCannotReleaseThePauseOfTheirOwnCar() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'admin_paused', owner_id = ?", idOf(ADMIN));

        // 2.Act
        final MockHttpServletResponse response = patch("{\"status\": \"active\"}", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals("admin_paused", carColumn("status"));
    }

    @Test
    void testACarPausedWithoutDocumentsStaysPausedWhenTheyAreCompleted() throws Exception {
        // 1.Arrange - only the CBU is missing
        final long documentId = insertDocumentOf(OWNER);
        jdbcTemplate.update("UPDATE users SET identity_file_id = ? WHERE email = ?", documentId, OWNER);
        jdbcTemplate.update("UPDATE cars SET status = 'paused', insurance_file_id = ?", documentId);

        // 2.Act
        userService.updateCbu(idOf(OWNER), "0".repeat(22));

        // 3.Assert
        assertEquals("paused", carColumn("status"));
    }

    @Test
    void testADescriptionLongerThanTheModelLimitIsAccepted() throws Exception {
        // 1.Arrange — the description and the model name have been validated once each, model last
        final String description = "A".repeat(39);
        // HSQLDB identities start at 0, which no URN accepts.
        jdbcTemplate.update("INSERT INTO car_brands (id, name, validated) VALUES (?, 'Limits', TRUE)", BRAND_ID);
        patch("{\"description\": \"Short\"}", OWNER);
        api.post(
                "/brands/" + BRAND_ID + "/models",
                VndMediaType.MODEL_V1_JSON,
                "{\"name\": \"Limit\", \"type\": \"sedan\"}",
                VndMediaType.MODEL_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));

        // 2.Act
        final MockHttpServletResponse response = patch("{\"description\": \"" + description + "\"}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(description, carColumn("description"));
    }

    @Test
    void testTheOwnerChoosesAModelOnlyOnce() throws Exception {
        // 1.Arrange
        insertModel(true);
        jdbcTemplate.update("UPDATE cars SET model_id = ?", BRAND_ID);

        // 2.Act
        final MockHttpServletResponse again = patch(CHOOSE_MODEL, OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, again.getStatus());
        assertEquals(String.valueOf(BRAND_ID), carColumn("model_id"));
    }

    @Test
    void testADeactivatedCarDoesNotGetAModel() throws Exception {
        // 1.Arrange
        insertModel(true);
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated'");

        // 2.Act
        final MockHttpServletResponse response = patch(CHOOSE_MODEL, OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertNull(carColumn("model_id"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"description\": \"New\"}", "{\"minimumRentalDays\": 3}"})
    void testADeactivatedCarIsNotEdited(final String body) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated'");
        final Map<String, Object> before = jdbcTemplate.queryForMap("SELECT * FROM cars");

        // 2.Act
        final MockHttpServletResponse response = patch(body, OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertTrue(response.getContentAsString().contains("car.invalidStatusTransition"));
        assertEquals(before, jdbcTemplate.queryForMap("SELECT * FROM cars"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/brands/" + BRAND_ID + "/models/9999", "/brands/9999/models/" + BRAND_ID})
    void testAUrnThatNamesNoModelOfTheBrandIsNotFound(final String modelUri) throws Exception {
        // 1.Arrange — the brand has one model, with its same id
        insertModel(true);

        // 2.Act
        final MockHttpServletResponse response = patch("{\"modelUri\": \"" + modelUri + "\"}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertNull(carColumn("model_id"));
    }

    @Test
    void testAUrnThatIsNotOfAModelIsABadRequest() throws Exception {
        // 1.Arrange — the owner's car, without a model

        // 2.Act
        final MockHttpServletResponse response = patch("{\"modelUri\": \"/brands/1\"}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testABlockedOwnerDoesNotChooseAModel() throws Exception {
        // 1.Arrange
        insertModel(true);
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = 'ADMIN' WHERE email = ?", OWNER);

        // 2.Act
        final MockHttpServletResponse response = patch(CHOOSE_MODEL, OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertNull(carColumn("model_id"));
    }

    @Test
    void testTheModelThatCompletesACarPublishesIt() throws Exception {
        // 1.Arrange
        insertModel(true);
        completeAllButTheModel();
        jdbcTemplate.update("UPDATE cars SET status = 'lack_doc'");

        // 2.Act
        final MockHttpServletResponse response = patch(CHOOSE_MODEL, OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("active", carColumn("status"));
    }

    @Test
    void testAPausedCarWithoutAModelIsNotResumed() throws Exception {
        // 1.Arrange
        completeAllButTheModel();
        jdbcTemplate.update("UPDATE cars SET status = 'paused'");

        // 2.Act
        final MockHttpServletResponse response = patch("{\"status\": \"active\"}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertTrue(response.getContentAsString().contains("car.activate.modelRequired"));
        assertEquals("paused", carColumn("status"));
    }

    @Test
    void testAMinimumWithDecimalsIsABadRequestAndIsNotTruncated() throws Exception {
        // 1.Arrange — the owner's car, with a minimum of one day

        // 2.Act
        final MockHttpServletResponse response = patch("{\"minimumRentalDays\": 2.7}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("1", carColumn("minimum_rental_days"));
    }

    @Test
    void testAPausedCarWithoutInsuranceIsNotResumed() throws Exception {
        // 1.Arrange — everything but the insurance
        completeAllButTheModel();
        insertModel(true);
        jdbcTemplate.update("UPDATE cars SET status = 'paused', model_id = ?, insurance_file_id = NULL", BRAND_ID);

        // 2.Act
        final MockHttpServletResponse response = patch("{\"status\": \"active\"}", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertTrue(response.getContentAsString().contains("car.activate.insuranceRequired"));
        assertEquals("paused", carColumn("status"));
    }

    @ParameterizedTest
    @CsvSource({ADMIN + ", true", OWNER + ", false"})
    void testAPendingModelIsApprovedOnlyWhenAnAdminChoosesIt(final String owner, final boolean approved)
            throws Exception {
        // 1.Arrange
        insertModel(false);
        jdbcTemplate.update("UPDATE cars SET owner_id = ?", idOf(owner));

        // 2.Act
        final MockHttpServletResponse response = patch(CHOOSE_MODEL, owner);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(String.valueOf(BRAND_ID), carColumn("model_id"));
        assertEquals(approved, jdbcTemplate.queryForObject("SELECT validated FROM car_models", Boolean.class));
    }

    /** The CBU, the identity document and the insurance of the car, and a photo. */
    private void completeAllButTheModel() {
        final long documentId = insertDocumentOf(OWNER);
        jdbcTemplate.update("UPDATE users SET cbu = ?, identity_file_id = ? WHERE email = ?",
                "0".repeat(22), documentId, OWNER);
        jdbcTemplate.update("UPDATE cars SET insurance_file_id = ?", documentId);
        jdbcTemplate.update("INSERT INTO images (image_name, content_type, byte_array) VALUES ('photo', 'image/png', ?)",
                new byte[] {1});
        jdbcTemplate.update("INSERT INTO car_pictures (car_id, image_id, display_order, created_at, updated_at)"
                + " SELECT c.id, i.id, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP FROM cars c, images i");
    }

    /** The one {@link #CHOOSE_MODEL} asks for. */
    private void insertModel(final boolean validated) {
        jdbcTemplate.update("INSERT INTO car_brands (id, name, validated) VALUES (?, 'Fiat', ?)", BRAND_ID, validated);
        jdbcTemplate.update("INSERT INTO car_models (id, brand_id, name, validated, type)"
                + " VALUES (?, ?, 'Cronos', ?, 'SEDAN')", BRAND_ID, BRAND_ID, validated);
    }

    private long insertDocumentOf(final String email) {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at)"
                        + " VALUES (?, ?, 'application/pdf', ?, 1, CURRENT_TIMESTAMP)",
                idOf(email), DOCUMENT, new byte[] {1});
        return jdbcTemplate.queryForObject("SELECT id FROM stored_files WHERE file_name = ?", Long.class, DOCUMENT);
    }

    private MockHttpServletResponse patch(final String body, final String signedInAs) throws Exception {
        return api.patch(
                "/cars/" + carId(),
                VndMediaType.CAR_V1_JSON,
                body,
                VndMediaType.CAR_PRIVATE_V1_JSON,
                ApiHttpClient.basic(signedInAs, PASSWORD));
    }

    private long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, PLATE);
    }

    private String carColumn(final String column) {
        return jdbcTemplate.queryForObject(
                "SELECT CAST(" + column + " AS VARCHAR(200)) FROM cars WHERE plate = ?", String.class, PLATE);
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
