package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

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
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** What {@code POST /cars} answers to an invalid car, sent as JSON or as the {@code car} part of a multipart. */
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
    private static final String OLD_CAR_WITHOUT_PLATE =
            "{\"modelUri\": \"/models/1\", \"year\": 1800, \"powertrain\": \"gasoline\", \"transmission\": \"manual\"}";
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
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "users");
    }

    @ParameterizedTest
    @CsvSource({
            "es, El año debe ser 1886 o posterior., La patente es obligatoria",
            "en, Year must be 1886 or later., Plate is required"
    })
    void testAJsonCarGetsTheYearErrorTogetherWithTheOtherFields(
            final String language, final String yearMessage, final String plateMessage) throws Exception {
        // 1.Arrange
        final String body = OLD_CAR_WITHOUT_PLATE;

        // 2.Act
        final MockHttpServletResponse response = publish(VndMediaType.CAR_V1_JSON, body, language);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(Map.of("year", yearMessage, "plate", plateMessage), errorsByField(response));
    }

    @Test
    void testTheCarPartOfAMultipartGetsTheYearErrorTogetherWithTheOtherFields() throws Exception {
        // 1.Arrange
        final String body = "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"car\"; filename=\"car\"\r\n"
                + "Content-Type: application/json\r\n\r\n"
                + OLD_CAR_WITHOUT_PLATE + "\r\n"
                + "--" + BOUNDARY + "--\r\n";

        // 2.Act
        final MockHttpServletResponse response =
                publish("multipart/form-data; boundary=" + BOUNDARY, body, "en");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(
                Map.of("year", "Year must be 1886 or later.", "plate", "Plate is required"),
                errorsByField(response));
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
        final MockHttpServletResponse response = publish(VndMediaType.CAR_V1_JSON, body, language);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(
                Map.of("brandName", brandMessage, "modelName", modelMessage, "type", typeMessage,
                        "plate", plateMessage),
                errorsByField(response));
    }

    private MockHttpServletResponse publish(final String contentType, final String body, final String language)
            throws Exception {
        return api.post(
                "/cars",
                contentType,
                body,
                VndMediaType.CAR_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD),
                request -> request.addHeader("Accept-Language", language));
    }

    /** A field with two errors shows both, joined. */
    private static Map<String, String> errorsByField(final MockHttpServletResponse response) throws Exception {
        final Map<String, String> errors = new TreeMap<>();
        for (final JsonNode error
                : MAPPER.readTree(response.getContentAsString(StandardCharsets.UTF_8)).path("errors")) {
            errors.merge(error.path("field").asText(), error.path("message").asText(),
                    (first, second) -> first + " | " + second);
        }
        return errors;
    }
}
