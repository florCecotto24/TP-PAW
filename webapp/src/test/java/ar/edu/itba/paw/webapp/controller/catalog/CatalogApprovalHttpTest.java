package ar.edu.itba.paw.webapp.controller.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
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

/** {@code PATCH /brands/{id}} and {@code PATCH /brands/{id}/models/{modelId}}: an admin approves a pending catalog entry. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CatalogApprovalHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String USER = "user@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String APPROVAL = "{\"validated\": true}";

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
        insertAccount(USER, "USER");
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Proposed', FALSE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Waiting', FALSE, 'SEDAN' FROM car_brands WHERE name = 'Proposed'");
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "car_models", "car_brands", "users");
    }

    @ParameterizedTest
    @CsvSource({
        "/brands/, car_brands, " + VndMediaType.BRAND_V1_JSON,
        "/brands/{brand}/models/, car_models, " + VndMediaType.MODEL_V1_JSON})
    void testAnAdminApprovesAPendingEntry(final String collection, final String table, final String type)
            throws Exception {
        // 1.Arrange
        final String entry = concrete(collection + idIn(table));

        // 2.Act
        final MockHttpServletResponse response = patch(entry, type, APPROVAL, ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final JsonNode body = JSON.readTree(response.getContentAsString());
        assertTrue(body.get("validated").asBoolean());
        assertTrue(body.get("links").get("self").asText().endsWith(entry));
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, table, "validated = TRUE"));
    }

    @ParameterizedTest
    @CsvSource({
        "/brands/, car_brands, " + VndMediaType.BRAND_V1_JSON,
        "/brands/{brand}/models/, car_models, " + VndMediaType.MODEL_V1_JSON})
    void testApprovingAnApprovedEntryAnswersTheEntry(final String collection, final String table, final String type)
            throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE " + table + " SET validated = TRUE");

        // 2.Act
        final MockHttpServletResponse response = patch(collection + idIn(table), type, APPROVAL, ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(JSON.readTree(response.getContentAsString()).get("validated").asBoolean());
    }

    @Test
    void testApprovingAModelApprovesItsPendingBrand() throws Exception {
        // 1.Arrange — a pending model of a pending brand

        // 2.Act
        patch("/brands/{brand}/models/" + idIn("car_models"), VndMediaType.MODEL_V1_JSON, APPROVAL, ADMIN);

        // 3.Assert
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "car_brands", "validated = TRUE"));
    }

    private static Stream<Arguments> bodiesThatApproveNothing() {
        return Stream.of("{\"validated\": false}", "{\"validated\": null}", "{}", "")
                .flatMap(body -> Stream.of(
                        Arguments.of("/brands/", "car_brands", VndMediaType.BRAND_V1_JSON, body),
                        Arguments.of("/brands/{brand}/models/", "car_models", VndMediaType.MODEL_V1_JSON, body)));
    }

    @ParameterizedTest
    @MethodSource("bodiesThatApproveNothing")
    void testABodyThatApprovesNothingIsABadRequest(
            final String collection, final String table, final String type, final String body) throws Exception {
        // 1.Arrange — the pending entries of setUp

        // 2.Act
        final MockHttpServletResponse response = patch(collection + idIn(table), type, body, ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, table, "validated = TRUE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"validated\": false}", "{\"validated\": null}", "{}"})
    void testABodyThatApprovesNothingNamesTheField(final String body) throws Exception {
        // 1.Arrange
        final String brand = "/brands/" + idIn("car_brands");

        // 2.Act
        final MockHttpServletResponse response = patch(brand, VndMediaType.BRAND_V1_JSON, body, ADMIN);

        // 3.Assert
        assertEquals("validated", JSON.readTree(response.getContentAsString())
                .path("errors").path(0).path("field").asText());
    }

    @ParameterizedTest
    @CsvSource({
        "/brands/, catalog.brand.notFound, " + VndMediaType.BRAND_V1_JSON,
        "/brands/{brand}/models/, catalog.model.notFound, " + VndMediaType.MODEL_V1_JSON})
    void testApprovingAMissingEntryIsNotFound(final String collection, final String code, final String type)
            throws Exception {
        // 1.Arrange — no entry has that id

        // 2.Act
        final MockHttpServletResponse response = patch(collection + "999999", type, APPROVAL, ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(code, JSON.readTree(response.getContentAsString()).get("code").asText());
    }

    @ParameterizedTest
    @CsvSource({"/brands/, car_brands", "/brands/{brand}/models/, car_models"})
    void testRejectingAPendingEntryDeletesIt(final String collection, final String table) throws Exception {
        // 1.Arrange - the pending entries of setUp

        // 2.Act
        final MockHttpServletResponse response = reject(collection + idIn(table));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, table));
    }

    @ParameterizedTest
    @CsvSource({
        "/brands/, car_brands, catalog.brand.validated",
        "/brands/{brand}/models/, car_models, catalog.model.validated"})
    void testRejectingAnApprovedEntryIsAConflict(final String collection, final String table, final String code)
            throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE " + table + " SET validated = TRUE");

        // 2.Act
        final MockHttpServletResponse response = reject(collection + idIn(table));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals(code, JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, table));
    }

    @ParameterizedTest
    @CsvSource({"/brands/, catalog.brand.notFound", "/brands/{brand}/models/, catalog.model.notFound"})
    void testRejectingAMissingEntryIsNotFound(final String collection, final String code) throws Exception {
        // 1.Arrange - no entry has that id

        // 2.Act
        final MockHttpServletResponse response = reject(collection + "999999");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(code, JSON.readTree(response.getContentAsString()).get("code").asText());
    }

    @ParameterizedTest
    @CsvSource({
        "/brands/, car_brands, " + VndMediaType.BRAND_V1_JSON,
        "/brands/{brand}/models/, car_models, " + VndMediaType.MODEL_V1_JSON})
    void testAnotherUserCannotApproveAnEntry(final String collection, final String table, final String type)
            throws Exception {
        // 1.Arrange — the pending entries of setUp

        // 2.Act
        final MockHttpServletResponse response = patch(collection + idIn(table), type, APPROVAL, USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @ParameterizedTest
    @CsvSource({"/brands/, car_brands", "/brands/{brand}/models/, car_models"})
    void testAnotherUserCannotRejectAnEntryAndItStays(final String collection, final String table) throws Exception {
        // 1.Arrange — the pending entries of setUp

        // 2.Act
        final MockHttpServletResponse response = reject(collection + idIn(table), USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, table));
    }

    private MockHttpServletResponse reject(final String path) throws Exception {
        return reject(path, ADMIN);
    }

    private MockHttpServletResponse reject(final String path, final String signedInAs) throws Exception {
        return api.delete(concrete(path), VndMediaType.ERROR_V1_JSON, ApiHttpClient.basic(signedInAs, PASSWORD));
    }

    private MockHttpServletResponse patch(
            final String path, final String type, final String body, final String signedInAs) throws Exception {
        return api.patch(concrete(path), type, body, type, ApiHttpClient.basic(signedInAs, PASSWORD));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testAModelIsNotUnderAnotherBrand(final boolean approve) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("INSERT INTO car_brands (id, name, validated) VALUES (9301, 'Other', TRUE)");
        final String path = "/brands/9301/models/" + idIn("car_models");

        // 2.Act
        final MockHttpServletResponse response =
                approve ? patch(path, VndMediaType.MODEL_V1_JSON, APPROVAL, ADMIN) : reject(path);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals("catalog.model.notFound", JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "car_models", "validated = FALSE"));
    }

    /** {@code {brand}} is the brand of setUp. */
    private String concrete(final String path) {
        return path.replace("{brand}", String.valueOf(jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM car_brands", Long.class)));
    }

    private long idIn(final String table) {
        return jdbcTemplate.queryForObject("SELECT id FROM " + table, Long.class);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
