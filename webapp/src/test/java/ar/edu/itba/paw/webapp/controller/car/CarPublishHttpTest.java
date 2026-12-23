package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import javax.imageio.ImageIO;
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

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** What {@code POST /cars} answers to a car sent as the {@code car} part of a multipart, with its files. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarPublishHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String OWNER = "owner@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String BOUNDARY = "car-publish-boundary";
    private static final long MODEL_ID = 7;
    private static final String OLD_CAR_WITHOUT_PLATE =
            "{\"modelUri\": \"/brands/1/models/1\", \"year\": 1800, \"powertrain\": \"gasoline\", \"transmission\": \"manual\"}";
    private static final String CAR_WITHOUT_PLATE_NOR_MODEL =
            "{\"powertrain\": \"gasoline\", \"transmission\": \"manual\"}";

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
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                OWNER, passwordEncoder.encode(PASSWORD));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate,
                "car_pictures", "cars", "images", "car_models", "car_brands", "stored_files", "users");
    }

    @ParameterizedTest
    @CsvSource({
            "es, El año debe ser 1886 o posterior., La patente es obligatoria",
            "en, Year must be 1886 or later., Plate is required"
    })
    void testACarGetsTheYearErrorTogetherWithTheOtherFields(
            final String language, final String yearMessage, final String plateMessage) throws Exception {
        // 1.Arrange
        final String body = OLD_CAR_WITHOUT_PLATE;

        // 2.Act
        final MockHttpServletResponse response = publish(body, language);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(Map.of("year", yearMessage, "plate", plateMessage), errorsByField(response));
    }

    @ParameterizedTest
    @ValueSource(strings = {VndMediaType.CAR_V1_JSON, "application/json", "text/plain"})
    void testACarPartOfAnotherTypeIsUnsupported(final String type) throws Exception {
        // 1.Arrange
        final String body = part("car", type, CAR_WITHOUT_PLATE_NOR_MODEL) + "--" + BOUNDARY + "--\r\n";

        // 2.Act
        final MockHttpServletResponse response = api.post("/cars", "multipart/form-data; boundary=" + BOUNDARY, body,
                VndMediaType.CAR_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, response.getStatus());
    }

    @Test
    void testACarWithAModelUriAndANewModelIsRejectedOnEachRepeatedField() throws Exception {
        // 1.Arrange
        final String car = "{\"modelUri\": \"/brands/1/models/1\", \"brandName\": \"Fiat\", \"modelName\": \"Uno\","
                + " \"type\": \"sedan\", \"plate\": \"AB123CD\", \"powertrain\": \"gasoline\","
                + " \"transmission\": \"manual\"}";

        // 2.Act
        final MockHttpServletResponse response = publish(car, "en");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(Set.of("brandName", "modelName", "type"), errorsByField(response).keySet());
    }

    @Test
    void testACarOutsideAMultipartIsUnsupported() throws Exception {
        // 1.Arrange — without a multipart there is no photo, and a car needs one
        completeTheOwner();
        insertTheModel();

        // 2.Act
        final MockHttpServletResponse response = api.post("/cars", VndMediaType.CAR_V1_JSON, publishedCar(),
                VndMediaType.CAR_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, response.getStatus());
    }

    @ParameterizedTest
    @CsvSource({
            "es, La marca es obligatoria, El modelo es obligatorio, El tipo es obligatorio, La patente es obligatoria",
            "en, Brand is required, Model is required, Type is required, Plate is required"
    })
    void testACarWithoutAModelGetsEachMissingFieldOnce(
            final String language,
            final String brandMessage,
            final String modelMessage,
            final String typeMessage,
            final String plateMessage) throws Exception {
        // 1.Arrange
        final String body = CAR_WITHOUT_PLATE_NOR_MODEL;

        // 2.Act
        final MockHttpServletResponse response = publish(body, language);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(
                Map.of("brandName", brandMessage, "modelName", modelMessage, "type", typeMessage,
                        "plate", plateMessage),
                errorsByField(response));
    }

    @Test
    void testPublishingWithTheUrnOfAModelAnswersTheCarWithThatModelAndItsCover() throws Exception {
        // 1.Arrange
        completeTheOwner();
        insertTheModel();

        // 2.Act
        final MockHttpServletResponse response = publishWithAPhoto(publishedCar());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        final JsonNode car = json(response);
        assertEquals("Cronos", car.get("modelName").asText());
        assertEquals("ABC123", car.get("plate").asText());
        assertEquals(response.getHeader("Location"), car.at("/links/self").asText());
        final long coverId = jdbcTemplate.queryForObject("SELECT id FROM car_pictures", Long.class);
        assertTrue(car.at("/links/cover").asText().endsWith("/pictures/" + coverId), car.toString());
    }

    @Test
    void testPublishingWithTheUrnOfAModelThatDoesNotExistIsNotFound() throws Exception {
        // 1.Arrange — an empty catalog
        completeTheOwner();

        // 2.Act
        final MockHttpServletResponse response = publishWithAPhoto(publishedCar());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "cars"));
    }

    @ParameterizedTest
    @CsvSource({"text/plain, a policy", "application/pdf, not a pdf"})
    void testPublishingWithAnInsuranceThatIsNotADocumentIsRejected(final String contentType, final String content)
            throws Exception {
        // 1.Arrange
        completeTheOwner();
        insertTheModel();

        // 2.Act
        final MockHttpServletResponse response =
                publishWithAPhoto(publishedCar(), part("insurance", contentType, content));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("car.insurance.invalid", json(response).path("code").asText());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "cars"));
    }

    @Test
    void testPublishingWithAnInsuranceKeepsItAndPutsTheCarOnTheMarket() throws Exception {
        // 1.Arrange
        completeTheOwner();
        insertTheModel();

        // 2.Act
        final MockHttpServletResponse response =
                publishWithAPhoto(publishedCar(), part("insurance", "application/pdf", "%PDF-1.4 policy"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "cars", "status = 'active' AND insurance_file_id IS NOT NULL"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB123CD", "ab123cd", " ab 123 cd "})
    void testThePlateIsKeptInCapitalsAndWithoutSpaces(final String plate) throws Exception {
        // 1.Arrange
        completeTheOwner();
        insertTheModel();

        // 2.Act
        final MockHttpServletResponse response = publishWithAPhoto(publishedCar(plate));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals("AB123CD", jdbcTemplate.queryForObject("SELECT plate FROM cars", String.class));
    }

    @Test
    void testThePlateOfAnotherCarOfTheOwnerIsAConflictHoweverItIsWritten() throws Exception {
        // 1.Arrange
        completeTheOwner();
        insertTheModel();
        publishWithAPhoto(publishedCar("ABC123"));

        // 2.Act
        final MockHttpServletResponse response = publishWithAPhoto(publishedCar("abc 123"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("car.plate.alreadyExists", json(response).path("code").asText());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "cars"));
    }

    @Test
    void testASpaceDoesNotCountForTheLengthOfAPlate() throws Exception {
        // 1.Arrange
        completeTheOwner();
        insertTheModel();

        // 2.Act
        final MockHttpServletResponse response = publishWithAPhoto(publishedCar("A    1"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(errorsByField(response).containsKey("plate"));
    }

    /** The CBU and the identity document that publishing asks for. */
    private void completeTheOwner() {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at)"
                        + " SELECT id, 'id.pdf', 'application/pdf', ?, 1, CURRENT_TIMESTAMP FROM users",
                new byte[] {1});
        jdbcTemplate.update("UPDATE users SET cbu = ?, identity_file_id = (SELECT MAX(id) FROM stored_files)",
                "0".repeat(22));
    }

    /** The model {@link #publishedCar} asks for. */
    private void insertTheModel() {
        jdbcTemplate.update("INSERT INTO car_brands (id, name, validated) VALUES (?, 'Fiat', TRUE)", MODEL_ID);
        jdbcTemplate.update("INSERT INTO car_models (id, brand_id, name, validated, type)"
                + " VALUES (?, ?, 'Cronos', TRUE, 'SEDAN')", MODEL_ID, MODEL_ID);
    }

    private static String publishedCar() {
        return publishedCar("ABC123");
    }

    private static String publishedCar(final String plate) {
        return "{\"modelUri\": \"/brands/" + MODEL_ID + "/models/" + MODEL_ID + "\", \"plate\": \"" + plate + "\","
                + " \"year\": 2020, \"powertrain\": \"gasoline\", \"transmission\": \"manual\"}";
    }

    private static String part(final String name, final String contentType, final String content) {
        return "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + name + "\"\r\n"
                + "Content-Type: " + contentType + "\r\n\r\n"
                + content + "\r\n";
    }

    private MockHttpServletResponse publishWithAPhoto(final String car, final String... otherParts) throws Exception {
        final ByteArrayOutputStream photo = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", photo);
        final ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write((part("car", VndMediaType.CAR_CREATE_V1_JSON, car) + String.join("", otherParts)
                + "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"pictures\"; filename=\"photo.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
        body.write(photo.toByteArray());
        body.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.ISO_8859_1));
        return api.post("/cars", "multipart/form-data; boundary=" + BOUNDARY, body.toByteArray(),
                VndMediaType.CAR_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private MockHttpServletResponse publish(final String car, final String language) throws Exception {
        return api.post(
                "/cars",
                "multipart/form-data; boundary=" + BOUNDARY,
                part("car", VndMediaType.CAR_CREATE_V1_JSON, car) + "--" + BOUNDARY + "--\r\n",
                VndMediaType.CAR_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD),
                request -> request.addHeader("Accept-Language", language));
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }

    /** A field with two errors shows both, joined. */
    private static Map<String, String> errorsByField(final MockHttpServletResponse response) throws Exception {
        final Map<String, String> errors = new TreeMap<>();
        for (final JsonNode error : json(response).path("errors")) {
            errors.merge(error.path("field").asText(), error.path("message").asText(),
                    (first, second) -> first + " | " + second);
        }
        return errors;
    }
}
