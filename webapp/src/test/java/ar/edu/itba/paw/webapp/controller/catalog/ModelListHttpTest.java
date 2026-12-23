package ar.edu.itba.paw.webapp.controller.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.StreamSupport;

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

/**
 * {@code GET /brands/{id}/models}, paginated and filtered by validation, and the brands that an admin finds with
 * {@code GET /brands?pendingModels=true}.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ModelListHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String USER = "user@example.com";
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
    private long fiatId;
    private long fordId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(USER, "USER");
        insertAccount(ADMIN, "ADMIN");
        fiatId = insertBrand("Fiat");
        fordId = insertBrand("Ford");
        insertModel(fiatId, "Argo", true);
        insertModel(fiatId, "Cronos", true);
        insertModel(fiatId, "Mobi", true);
        insertModel(fiatId, "Pulse", false);
        insertModel(fordId, "Fiesta", true);
        insertModel(fordId, "Maverick", false);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "car_models", "car_brands", "users");
    }

    @Test
    void testAPageOfABrandCarriesTheTotalOfTheBrand() throws Exception {
        // 1.Arrange — three validated models of the brand

        // 2.Act
        final MockHttpServletResponse response = list(null, fiatId, "page", "2", "pageSize", "2");

        // 3.Assert
        assertEquals(List.of("Mobi"), names(response));
        assertEquals("3", response.getHeader("X-Total-Count"));
    }

    @Test
    void testTheNextLinkIsUnderTheBrand() throws Exception {
        // 1.Arrange — three validated models of the brand

        // 2.Act
        final MockHttpServletResponse response = list(null, fiatId, "pageSize", "2");

        // 3.Assert
        final String next = response.getHeaders("Link").stream()
                .filter(link -> link.contains("rel=\"next\"")).findFirst().orElse("");
        assertTrue(next.contains("/brands/" + fiatId + "/models?"), next);
        assertTrue(next.contains("page=2"), next);
    }

    @Test
    void testABrandWithManyModelsComesInOnePageByDefault() throws Exception {
        // 1.Arrange
        final int models = 30;
        for (int i = 0; i < models; i++) {
            insertModel(fordId, "Model " + i, true);
        }

        // 2.Act
        final MockHttpServletResponse response = list(null, fordId);

        // 3.Assert
        assertEquals(models + 1, names(response).size());
    }

    @Test
    void testEveryModelNamesItselfUnderItsBrand() throws Exception {
        // 1.Arrange — one validated model of the brand
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = 'Fiesta'", Long.class);

        // 2.Act
        final JsonNode links = JSON.readTree(list(null, fordId).getContentAsString()).get(0).get("links");

        // 3.Assert
        final String brand = "/api/brands/" + fordId;
        assertTrue(links.get("brand").asText().endsWith(brand), links::toString);
        assertTrue(links.get("self").asText().endsWith(brand + "/models/" + modelId), links::toString);
    }

    @Test
    void testAModelIsReadUnderItsBrandOnly() throws Exception {
        // 1.Arrange
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = 'Fiesta'", Long.class);

        // 2.Act
        final int underItsBrand = api.get(
                "/brands/" + fordId + "/models/" + modelId, VndMediaType.MODEL_V1_JSON, null).getStatus();
        final int underAnother = api.get(
                "/brands/" + fiatId + "/models/" + modelId, VndMediaType.MODEL_V1_JSON, null).getStatus();

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, underItsBrand);
        assertEquals(HttpServletResponse.SC_NOT_FOUND, underAnother);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/models", "/models/1"})
    void testThereAreNoModelsOutsideABrand(final String path) throws Exception {
        // 1.Arrange — two brands with models

        // 2.Act
        final MockHttpServletResponse response = api.get(path, null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testTheModelsOfAMissingBrandAreNotFound() throws Exception {
        // 1.Arrange — no brand has that id

        // 2.Act
        final MockHttpServletResponse response = list(null, 999999);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAnAdminFindsTheBrandsWithPendingModels() throws Exception {
        // 1.Arrange — an approved brand and a pending one with pending models, and one without any
        final long pendingId = insertBrand("Zanella");
        jdbcTemplate.update("UPDATE car_brands SET validated = FALSE WHERE id = ?", pendingId);
        insertModel(pendingId, "Ceccato", false);
        insertBrand("Honda");
        jdbcTemplate.update("DELETE FROM car_models WHERE name = 'Maverick'");

        // 2.Act
        final MockHttpServletResponse response = brandsWithPendingModels(ADMIN, "true");

        // 3.Assert
        assertEquals(List.of("Fiat", "Zanella"), names(response));
        assertEquals("2", response.getHeader("X-Total-Count"));
    }

    @Test
    void testAnotherUserCannotAskForTheBrandsWithPendingModels() throws Exception {
        // 1.Arrange — two brands, each with a pending model

        // 2.Act
        final MockHttpServletResponse response = brandsWithPendingModels(USER, "true");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAPendingModelsThatIsNeitherTrueNorFalseIsABadRequest() throws Exception {
        // 1.Arrange — two brands, each with a pending model

        // 2.Act
        final MockHttpServletResponse response = brandsWithPendingModels(ADMIN, "maybe");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testAnAdminGetsThePendingModelsOfOneBrand() throws Exception {
        // 1.Arrange — two brands, each with a pending model

        // 2.Act
        final MockHttpServletResponse response = list(ADMIN, fiatId, "validated", "false");

        // 3.Assert
        assertEquals(List.of("Pulse"), names(response));
    }

    @Test
    void testAnotherUserCannotAskForThePendingModels() throws Exception {
        // 1.Arrange — two brands, each with a pending model

        // 2.Act
        final MockHttpServletResponse response = list(USER, fiatId, "validated", "false");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testPastTheLastPageThereIsNoContentAndALinkBack() throws Exception {
        // 1.Arrange — one page of validated models

        // 2.Act
        final MockHttpServletResponse response = list(null, fordId, "page", "9");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertTrue(response.getHeaders("Link").stream().anyMatch(link -> link.contains("rel=\"last\"")));
    }

    @Test
    void testAValidatedThatIsNeitherTrueNorFalseIsABadRequest() throws Exception {
        // 1.Arrange — an admin, who may ask for the pending models

        // 2.Act
        final MockHttpServletResponse response = list(ADMIN, fiatId, "validated", "maybe");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    /** {@code signedInAs} null asks without a session; {@code params} are name, value pairs. */
    private MockHttpServletResponse list(final String signedInAs, final long brandId, final String... params)
            throws Exception {
        return get("/brands/" + brandId + "/models", VndMediaType.MODEL_LIST_V1_JSON, signedInAs, params);
    }

    private MockHttpServletResponse brandsWithPendingModels(final String signedInAs, final String value)
            throws Exception {
        return get("/brands", VndMediaType.BRAND_LIST_V1_JSON, signedInAs, "pendingModels", value);
    }

    private MockHttpServletResponse get(
            final String path, final String accept, final String signedInAs, final String... params) throws Exception {
        return api.get(
                path,
                accept,
                signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD),
                request -> {
                    final StringBuilder query = new StringBuilder();
                    for (int i = 0; i < params.length; i += 2) {
                        query.append(i == 0 ? "" : "&").append(params[i]).append('=')
                                .append(URLEncoder.encode(params[i + 1], StandardCharsets.UTF_8));
                        request.setParameter(params[i], params[i + 1]);
                    }
                    if (params.length > 0) {
                        request.setQueryString(query.toString());
                    }
                });
    }

    private static List<String> names(final MockHttpServletResponse response) throws Exception {
        final JsonNode items = JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        return StreamSupport.stream(items.spliterator(), false).map(item -> item.get("name").asText()).toList();
    }

    private long insertBrand(final String name) {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, TRUE)", name);
        return jdbcTemplate.queryForObject("SELECT id FROM car_brands WHERE name = ?", Long.class, name);
    }

    private void insertModel(final long brandId, final String name, final boolean validated) {
        jdbcTemplate.update("INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, ?, ?, 'SEDAN')",
                brandId, name, validated);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
