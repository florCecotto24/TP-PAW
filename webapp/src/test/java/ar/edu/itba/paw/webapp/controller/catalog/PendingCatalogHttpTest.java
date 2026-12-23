package ar.edu.itba.paw.webapp.controller.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.charset.StandardCharsets;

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
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.util.StreamUtils;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** A brand and a model waiting for approval, proposed by the owner of a car that uses them. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class PendingCatalogHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OWNER = "owner@example.com";
    private static final String STRANGER = "stranger@example.com";
    private static final String ADMIN = "admin@example.com";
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
        insertAccount(OWNER, "USER");
        insertAccount(STRANGER, "USER");
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Proposed', FALSE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Waiting', FALSE, 'SEDAN' FROM car_brands WHERE name = 'Proposed'");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, model_id)"
                        + " SELECT u.id, 'PND001', 'MANUAL', 'GASOLINE', m.id FROM users u, car_models m"
                        + " WHERE u.email = ? AND m.name = 'Waiting'",
                OWNER);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "cars", "car_models", "car_brands", "users");
    }

    @ParameterizedTest
    @CsvSource({",", STRANGER, OWNER, ADMIN})
    void testAPendingModelIsReadableByUriForEveryone(final String email) throws Exception {
        // 1.Arrange
        final long modelId = jdbcTemplate.queryForObject("SELECT id FROM car_models WHERE name = 'Waiting'", Long.class);

        // 2.Act
        final MockHttpServletResponse response = get(concrete("/brands/{brand}/models/" + modelId), VndMediaType.MODEL_V1_JSON, email);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertFalse(JSON.readTree(response.getContentAsString()).get("validated").asBoolean());
    }

    @ParameterizedTest
    @CsvSource({",", STRANGER, OWNER, ADMIN})
    void testAPendingBrandIsReadableByUriForEveryone(final String email) throws Exception {
        // 1.Arrange
        final long brandId = jdbcTemplate.queryForObject("SELECT id FROM car_brands WHERE name = 'Proposed'", Long.class);

        // 2.Act
        final MockHttpServletResponse response = get("/brands/" + brandId, VndMediaType.BRAND_V1_JSON, email);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertFalse(JSON.readTree(response.getContentAsString()).get("validated").asBoolean());
    }

    @Test
    void testACreatedBrandIsReadableAtItsLocationForCreatorAndAnonymous() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse created = api.post(
                "/brands", VndMediaType.BRAND_V1_JSON, "{\"name\":\"NewBrand\"}",
                VndMediaType.BRAND_V1_JSON, ApiHttpClient.basic(STRANGER, PASSWORD));
        assertEquals(HttpServletResponse.SC_CREATED, created.getStatus());
        final String path = URI.create(created.getHeader("Location")).getPath().replaceFirst("^.*/api", "");

        // 2.Act
        final MockHttpServletResponse byCreator = get(path, VndMediaType.BRAND_V1_JSON, STRANGER);
        final MockHttpServletResponse anonymous = get(path, VndMediaType.BRAND_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, byCreator.getStatus());
        assertFalse(JSON.readTree(byCreator.getContentAsString()).get("validated").asBoolean());
        assertEquals(HttpServletResponse.SC_OK, anonymous.getStatus());
        assertFalse(JSON.readTree(anonymous.getContentAsString()).get("validated").asBoolean());
    }

    @Test
    void testACreatedModelIsReadableAtItsLocationForCreatorAndAnonymous() throws Exception {
        // 1.Arrange
        final long brandId = jdbcTemplate.queryForObject("SELECT id FROM car_brands WHERE name = 'Proposed'", Long.class);
        final MockHttpServletResponse created = api.post(
                "/brands/" + brandId + "/models", VndMediaType.MODEL_V1_JSON,
                "{\"name\":\"NewModel\",\"type\":\"sedan\"}",
                VndMediaType.MODEL_V1_JSON, ApiHttpClient.basic(STRANGER, PASSWORD));
        assertEquals(HttpServletResponse.SC_CREATED, created.getStatus());
        final String path = URI.create(created.getHeader("Location")).getPath().replaceFirst("^.*/api", "");

        // 2.Act
        final MockHttpServletResponse byCreator = get(path, VndMediaType.MODEL_V1_JSON, STRANGER);
        final MockHttpServletResponse anonymous = get(path, VndMediaType.MODEL_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, byCreator.getStatus());
        assertFalse(JSON.readTree(byCreator.getContentAsString()).get("validated").asBoolean());
        assertEquals(HttpServletResponse.SC_OK, anonymous.getStatus());
        assertFalse(JSON.readTree(anonymous.getContentAsString()).get("validated").asBoolean());
    }

    @ParameterizedTest
    @CsvSource({"car_brands, /brands/, catalog.brand.validated", "car_models, /brands/{brand}/models/, catalog.model.validated"})
    void testAnApprovedEntryIsNotRejected(final String table, final String collection, final String code)
            throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE " + table + " SET validated = TRUE");
        final long id = jdbcTemplate.queryForObject("SELECT id FROM " + table, Long.class);

        // 2.Act
        final MockHttpServletResponse response =
                api.delete(concrete(collection + id), null, ApiHttpClient.basic(ADMIN, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertTrue(response.getContentAsString().contains(code));
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, table));
    }

    @ParameterizedTest
    @CsvSource({
        "car_brands, /brands/, active, lack_doc",
        "car_models, /brands/{brand}/models/, active, lack_doc",
        "car_models, /brands/{brand}/models/, unavailable, lack_doc",
        "car_models, /brands/{brand}/models/, paused, paused"})
    void testARejectedEntryLeavesItsCarsWithoutAModelAndOffTheMarket(
            final String table, final String collection, final String status, final String expected) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = ?", status);
        final long id = jdbcTemplate.queryForObject("SELECT id FROM " + table, Long.class);

        // 2.Act
        final MockHttpServletResponse response =
                api.delete(concrete(collection + id), null, ApiHttpClient.basic(ADMIN, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_models"));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_brands"));
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "cars", "model_id IS NULL AND status = '" + expected + "'"));
    }

    @ParameterizedTest
    @CsvSource({
        "active, true, lack_doc",
        "unavailable, true, lack_doc",
        "paused, true, paused",
        "admin_paused, true, admin_paused",
        "deactivated, true, deactivated",
        "active, false, active"})
    void testTheMigrationTakesOffTheMarketTheCarsAlreadyWithoutAModel(
            final String status, final boolean withoutModel, final String expected) throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = ?", status);
        if (withoutModel) {
            jdbcTemplate.update("UPDATE cars SET model_id = NULL");
        }
        final String migration = StreamUtils.copyToString(
                new ClassPathResource("db/migration/V69__cars_without_model_lack_doc.sql").getInputStream(),
                StandardCharsets.UTF_8);

        // 2.Act
        jdbcTemplate.execute(migration);

        // 3.Assert
        assertEquals(expected, jdbcTemplate.queryForObject("SELECT status FROM cars", String.class));
    }

    /** {@code signedInAs} null asks without a session. */
    private String concrete(final String path) {
        return path.replace("{brand}", String.valueOf(jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands", Long.class)));
    }

    private MockHttpServletResponse get(final String path, final String accept, final String signedInAs)
            throws Exception {
        return api.get(path, accept, signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD));
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
