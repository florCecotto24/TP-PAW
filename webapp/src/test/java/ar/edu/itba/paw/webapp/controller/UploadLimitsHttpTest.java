package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/**
 * Uploads over their limit through the real filters down to an in-memory database. A megabyte counts as one
 * kibibyte here, so the configured limits stay and the files are small.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long",
        "app.upload.bytes-per-binary-megabyte=1024"
})
class UploadLimitsHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String OWNER = "owner@example.com";
    private static final String RIDER = "rider@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String BOUNDARY = "upload-limits-boundary";
    private static final int KIB = 1024;
    private static final int CHAT_MULTIPART_MAX_BYTES = 50176;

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
        insertAccount(OWNER);
        insertAccount(RIDER);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'UPL001', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " SELECT ?, id, ?, ?, 'pending', ?, ? FROM cars WHERE plate = 'UPL001'",
                idOf(RIDER),
                LocalDate.of(2026, 4, 1).atStartOfDay(),
                LocalDate.of(2026, 4, 3).atStartOfDay(),
                LocalDate.of(2026, 3, 1).atStartOfDay(),
                LocalDate.of(2026, 3, 1).atStartOfDay());
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reservations", "cars", "users");
    }

    @Test
    void testAPaymentReceiptOverItsLimitIsTooLargeInTheLanguageOfTheRequest() throws Exception {
        // 1.Arrange
        final long reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        final String receipt = "x".repeat(5 * KIB + 1);

        // 2.Act
        final MockHttpServletResponse response = api.post(
                "/reservations/" + reservationId + "/payment-receipt",
                "application/pdf",
                receipt,
                null,
                ApiHttpClient.basic(RIDER, PASSWORD),
                request -> {
                    request.setMethod("PUT");
                    request.addHeader("Accept-Language", "es");
                });

        // 3.Assert
        assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, response.getStatus());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType());
        assertEquals("reservation.paymentReceipt.tooLarge", json(response).path("code").asText());
        assertEquals("Cada archivo del comprobante puede pesar como máximo 5 MB.",
                json(response).path("message").asText());
    }

    @ParameterizedTest
    @CsvSource({
            "pictures, image/png, 20481, image.file.tooLarge",
            "pictures, video/mp4, 25601, car.gallery.video.tooLarge",
            "insurance, application/pdf, 5121, car.insurance.tooLarge"
    })
    void testAPublishPartOverTheLimitOfItsTypeIsTooLarge(
            final String name, final String contentType, final int size, final String code) throws Exception {
        // 1.Arrange
        final String body = part("car", VndMediaType.CAR_CREATE_V1_JSON, "{}") + part(name, contentType, "x".repeat(size));

        // 2.Act
        final MockHttpServletResponse response = publish(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, response.getStatus());
        assertEquals(code, json(response).path("code").asText());
    }

    @Test
    void testACarPartOverItsLimitIsTooLarge() throws Exception {
        // 1.Arrange
        final String body = part("car", VndMediaType.CAR_CREATE_V1_JSON,
                "{\"description\": \"" + "x".repeat(16 * KIB) + "\"}");

        // 2.Act
        final MockHttpServletResponse response = publish(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, response.getStatus());
        assertEquals("error.payloadTooLarge", json(response).path("code").asText());
    }

    @Test
    void testAPublishWithMorePicturesThanTheGalleryTakesIsABadRequest() throws Exception {
        // 1.Arrange
        final String body = part("car", VndMediaType.CAR_CREATE_V1_JSON, "{}") + part("pictures", "image/png", "x").repeat(9);

        // 2.Act
        final MockHttpServletResponse response = publish(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("car.gallery.tooManyItems", json(response).path("code").asText());
    }

    @ParameterizedTest
    @CsvSource({
            "/cars, 267265",
            "/cars/1/pictures, 29697",
            "/reservations/1/messages, 50177",
            "/reviews, 53249"
    })
    void testAMultipartDeclaringMoreThanItsEndpointTakesIsTooLargeBeforeItIsRead(
            final String path, final long contentLength) throws Exception {
        // 1.Arrange
        final String body = "--" + BOUNDARY + "--\r\n";

        // 2.Act
        final MockHttpServletResponse response = postMultipart(path, body, contentLength);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, response.getStatus());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType());
        assertEquals("error.payloadTooLarge", json(response).path("code").asText());
        assertEquals("Los datos enviados son demasiado grandes.", json(response).path("message").asText());
    }

    @Test
    void testAMultipartWithoutContentLengthIsTooLargeOnceItPassesTheLimit() throws Exception {
        // 1.Arrange
        final String body = part("file", "application/pdf", "x".repeat(CHAT_MULTIPART_MAX_BYTES))
                + "--" + BOUNDARY + "--\r\n";

        // 2.Act
        final MockHttpServletResponse response = postMultipart(chatPath(), body, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, response.getStatus());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType());
        assertEquals("error.payloadTooLarge", json(response).path("code").asText());
    }

    @Test
    void testAMultipartLongerThanItDeclaresIsTooLarge() throws Exception {
        // 1.Arrange
        final String body = chatMessageOf(CHAT_MULTIPART_MAX_BYTES + 1);

        // 2.Act
        final MockHttpServletResponse response = postMultipart(chatPath(), body, 10L);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, response.getStatus());
        assertEquals("error.payloadTooLarge", json(response).path("code").asText());
    }

    @Test
    void testAMultipartOfExactlyTheLimitIsAccepted() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE reservations SET status = 'accepted'");
        final String body = chatMessageOf(CHAT_MULTIPART_MAX_BYTES);

        // 2.Act
        final MockHttpServletResponse response =
                postMultipart(chatPath(), body, (long) CHAT_MULTIPART_MAX_BYTES);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
    }

    @Test
    void testABodyThatIsNotMultipartHasNoMultipartLimit() throws Exception {
        // 1.Arrange
        final String body = "{}";

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/cars/" + jdbcTemplate.queryForObject("SELECT id FROM cars", Long.class),
                VndMediaType.CAR_V1_JSON,
                body,
                VndMediaType.CAR_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD),
                request -> request.addHeader("Content-Length", "267265"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    private String chatPath() {
        return "/reservations/" + jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class) + "/messages";
    }

    /** A valid message, padded before its first boundary up to {@code size} bytes. */
    private static String chatMessageOf(final int size) {
        final String message = "\r\n--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"body\"\r\n\r\n"
                + "hello\r\n"
                + "--" + BOUNDARY + "--\r\n";
        return "x".repeat(size - message.length()) + message;
    }

    private MockHttpServletResponse postMultipart(final String path, final String body, final Long contentLength)
            throws Exception {
        return api.post(
                path,
                "multipart/form-data; boundary=" + BOUNDARY,
                body,
                null,
                ApiHttpClient.basic(RIDER, PASSWORD),
                request -> {
                    request.addHeader("Accept-Language", "es");
                    if (contentLength != null) {
                        request.addHeader("Content-Length", contentLength.toString());
                    }
                });
    }

    private MockHttpServletResponse publish(final String parts) throws Exception {
        return api.post(
                "/cars",
                "multipart/form-data; boundary=" + BOUNDARY,
                parts + "--" + BOUNDARY + "--\r\n",
                VndMediaType.CAR_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private static String part(final String name, final String contentType, final String content) {
        return "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + name + "\"\r\n"
                + "Content-Type: " + contentType + "\r\n\r\n"
                + content + "\r\n";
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

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }
}
