package ar.edu.itba.paw.webapp.controller.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** {@code POST /brands/{id}/models}: a user proposes a model of the brand. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ModelCreationHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String USER = "user@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final long BRAND = 9401;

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
                USER, passwordEncoder.encode(PASSWORD));
        jdbcTemplate.update("INSERT INTO car_brands (id, name, validated) VALUES (?, 'Fiat', TRUE)", BRAND);
        jdbcTemplate.update(
                "INSERT INTO car_models (id, brand_id, name, validated, type)"
                        + " VALUES (9402, ?, 'Argo', TRUE, 'HATCHBACK')", BRAND);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "car_models", "car_brands", "users");
    }

    @Test
    void testAProposedModelIsCreatedPending() throws Exception {
        // 1.Arrange — a brand without that model

        // 2.Act
        final MockHttpServletResponse response = create(BRAND, "Cronos");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        final JsonNode body = JSON.readTree(response.getContentAsString());
        assertFalse(body.get("validated").asBoolean());
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "car_models", "name = 'Cronos' AND validated = FALSE AND brand_id = " + BRAND));
    }

    @Test
    void testTheLocationIsTheUrnOfTheModelUnderItsBrand() throws Exception {
        // 1.Arrange — a brand without that model

        // 2.Act
        final MockHttpServletResponse response = create(BRAND, "Cronos");

        // 3.Assert
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = 'Cronos'", Long.class);
        final String location = response.getHeader("Location");
        assertTrue(location.endsWith("/api/brands/" + BRAND + "/models/" + modelId), location);
        assertEquals(location, JSON.readTree(response.getContentAsString()).at("/links/self").asText());
    }

    @Test
    void testAModelOfAMissingBrandIsNotFound() throws Exception {
        // 1.Arrange — no brand has that id

        // 2.Act
        final MockHttpServletResponse response = create(999999, "Cronos");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals("catalog.brand.notFound", JSON.readTree(response.getContentAsString()).get("code").asText());
    }

    @Test
    void testAModelTheBrandAlreadyHasIsAConflict() throws Exception {
        // 1.Arrange — the brand has the model Argo

        // 2.Act
        final MockHttpServletResponse response = create(BRAND, "argo");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
    }

    @Test
    void testAModelWithoutANameIsABadRequest() throws Exception {
        // 1.Arrange — the brand of setUp

        // 2.Act
        final MockHttpServletResponse response = create(BRAND, " ");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("name", JSON.readTree(response.getContentAsString()).get("errors").get(0).get("field").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {"false", "12", "1.5"})
    void testANameThatIsNotTextIsABadRequest(final String name) throws Exception {
        // 1.Arrange — the brand of setUp

        // 2.Act
        final MockHttpServletResponse response = api.post(
                "/brands/" + BRAND + "/models", VndMediaType.MODEL_V1_JSON,
                "{\"name\": " + name + ", \"type\": \"sedan\"}", VndMediaType.MODEL_V1_JSON,
                ApiHttpClient.basic(USER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    private MockHttpServletResponse create(final long brandId, final String name) throws Exception {
        final String body = JSON.writeValueAsString(JSON.createObjectNode().put("name", name).put("type", "sedan"));
        return api.post("/brands/" + brandId + "/models", VndMediaType.MODEL_V1_JSON, body, VndMediaType.MODEL_V1_JSON,
                ApiHttpClient.basic(USER, PASSWORD));
    }
}
