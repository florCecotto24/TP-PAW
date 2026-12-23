package ar.edu.itba.paw.webapp.controller.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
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
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** {@code GET /brands/{id}/models/{modelId}/price-insight}: three cars of a model, the only car of another, and one of a pending one. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ModelPriceInsightHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String API = "http://localhost/paw-2026a-08/api";
    private static final String OWNER = "owner@example.com";
    private static final String STRANGER = "stranger@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String COMMON = "Common";
    private static final String SINGLE = "Single";
    private static final String WAITING = "Waiting";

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
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Known', TRUE)");
        insertModel(COMMON, true);
        insertModel(SINGLE, true);
        insertModel(WAITING, false);
        insertOfferedCar(9501, "COM050", COMMON, 50);
        insertOfferedCar(9502, "COM100", COMMON, 100);
        insertOfferedCar(9503, "COM150", COMMON, 150);
        insertOfferedCar(9504, "SIN001", SINGLE, 100);
        insertOfferedCar(9505, "WAI001", WAITING, 100);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "car_availability", "cars", "car_models", "car_brands", "users");
    }

    @Test
    void testTheLinkOfAModelLeadsToTheStatisticsOfAllItsCars() throws Exception {
        // 1.Arrange
        final String link = priceInsightLink(modelsPath() + modelId(COMMON), VndMediaType.MODEL_V1_JSON);

        // 2.Act
        final MockHttpServletResponse response = follow(link);

        // 3.Assert
        assertInsight(response, link, 50, 150, 100, 3);
    }

    @Test
    void testTheLinkOfACarLeadsToTheStatisticsOfTheOtherCars() throws Exception {
        // 1.Arrange
        final String link = priceInsightLink("/cars/" + carId("COM050"), VndMediaType.CAR_SUMMARY_V1_JSON);

        // 2.Act
        final MockHttpServletResponse response = follow(link);

        // 3.Assert
        assertInsight(response, link, 100, 150, 125, 2);
    }

    @Test
    void testTheStatisticsLinkTheirModel() throws Exception {
        // 1.Arrange
        final String link = priceInsightLink("/cars/" + carId("COM050"), VndMediaType.CAR_SUMMARY_V1_JSON);

        // 2.Act
        final MockHttpServletResponse response = follow(link);

        // 3.Assert
        assertEquals(API + modelsPath() + modelId(COMMON),
                JSON.readTree(response.getContentAsString()).path("links").path("model").asText());
    }

    @Test
    void testAModelWithASingleCarHasNoStatistics() throws Exception {
        // 1.Arrange — one car of the model

        // 2.Act
        final MockHttpServletResponse response = priceInsight(modelId(SINGLE), null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testTheOnlyCarOfAModelHasNothingToCompareWith() throws Exception {
        // 1.Arrange
        final String onlyCar = API + "/cars/" + carId("SIN001");

        // 2.Act
        final MockHttpServletResponse response = priceInsight(modelId(SINGLE), onlyCar, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @ParameterizedTest
    @CsvSource({
        "," + HttpServletResponse.SC_NO_CONTENT,
        STRANGER + "," + HttpServletResponse.SC_NO_CONTENT,
        OWNER + "," + HttpServletResponse.SC_NO_CONTENT,
        ADMIN + "," + HttpServletResponse.SC_NO_CONTENT})
    void testTheStatisticsOfAPendingModelAreNoContentForEveryone(final String email, final int expectedStatus)
            throws Exception {
        // 1.Arrange — a car of a pending model

        // 2.Act
        final MockHttpServletResponse response = priceInsight(modelId(WAITING), null, email);

        // 3.Assert
        assertEquals(expectedStatus, response.getStatus());
    }

    @Test
    void testAMissingModelIsNotFound() throws Exception {
        // 1.Arrange — no model has that id

        // 2.Act
        final MockHttpServletResponse response = priceInsight(999999, null, null);

        // 3.Assert
        assertNotFound(response, "catalog.model.notFound");
    }

    @Test
    void testAModelOfAnotherBrandIsNotFound() throws Exception {
        // 1.Arrange
        final String underItsBrand = modelsPath() + modelId(COMMON) + "/price-insight";
        jdbcTemplate.update("INSERT INTO car_brands (id, name, validated) VALUES (9500, 'Other', TRUE)");
        final String underAnother = underItsBrand.replaceFirst("^/brands/\\d+/", "/brands/9500/");

        // 2.Act
        final MockHttpServletResponse response = get(underAnother, null, null);

        // 3.Assert
        assertNotFound(response, "catalog.model.notFound");
    }

    @Test
    void testExcludingACarOfAnotherModelIsNotFound() throws Exception {
        // 1.Arrange
        final String otherCar = API + "/cars/" + carId("SIN001");

        // 2.Act
        final MockHttpServletResponse response = priceInsight(modelId(COMMON), otherCar, null);

        // 3.Assert
        assertNotFound(response, "car.notFound");
    }

    @Test
    void testExcludingAPausedCarIsNotFoundForAStranger() throws Exception {
        // 1.Arrange
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE plate = 'COM050'");
        final String pausedCar = API + "/cars/" + carId("COM050");

        // 2.Act
        final MockHttpServletResponse response = priceInsight(modelId(COMMON), pausedCar, STRANGER);

        // 3.Assert
        assertNotFound(response, "car.notFound");
    }

    @Test
    void testExcludingWhatIsNotACarIsABadRequest() throws Exception {
        // 1.Arrange
        final String user = API + "/users/1";

        // 2.Act
        final MockHttpServletResponse response = priceInsight(modelId(COMMON), user, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    private static void assertInsight(
            final MockHttpServletResponse response,
            final String self,
            final int min,
            final int max,
            final int average,
            final int cars) throws Exception {
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final JsonNode insight = JSON.readTree(response.getContentAsString());
        assertEquals(min, insight.get("minPrice").asInt());
        assertEquals(max, insight.get("maxPrice").asInt());
        assertEquals(average, insight.get("averagePrice").asInt());
        assertEquals(cars, insight.get("sampleCount").asInt());
        assertEquals(self, insight.get("links").get("self").asText());
    }

    private static void assertNotFound(final MockHttpServletResponse response, final String code) throws Exception {
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(code, JSON.readTree(response.getContentAsString()).get("code").asText());
    }

    private String priceInsightLink(final String path, final String type) throws Exception {
        return JSON.readTree(api.get(path, type, null).getContentAsString())
                .get("links").get("price-insight").asText();
    }

    private MockHttpServletResponse follow(final String link) throws Exception {
        final URI uri = URI.create(link);
        return get(uri.getPath().replaceFirst("^.*/api", ""), uri.getRawQuery(), null);
    }

    /** {@code excludeCar} null leaves the parameter out; {@code signedInAs} null asks without a session. */
    private MockHttpServletResponse priceInsight(
            final long modelId, final String excludeCar, final String signedInAs) throws Exception {
        return get(modelsPath() + modelId + "/price-insight",
                excludeCar == null ? null : "excludeCar=" + URLEncoder.encode(excludeCar, StandardCharsets.UTF_8),
                signedInAs);
    }

    private MockHttpServletResponse get(final String path, final String query, final String signedInAs)
            throws Exception {
        return api.get(path, VndMediaType.PRICE_MARKET_INSIGHT_V1_JSON,
                signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD),
                request -> request.setQueryString(query));
    }

    private String modelsPath() {
        return "/brands/" + jdbcTemplate.queryForObject("SELECT id FROM car_brands", Long.class) + "/models/";
    }

    private long modelId(final String name) {
        return jdbcTemplate.queryForObject("SELECT id FROM car_models WHERE name = ?", Long.class, name);
    }

    private long carId(final String plate) {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private void insertModel(final String name, final boolean validated) {
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, ?, ?, 'SEDAN' FROM car_brands",
                name, validated);
    }

    private void insertOfferedCar(
            final long id, final String plate, final String model, final int dayPrice) {
        jdbcTemplate.update(
                "INSERT INTO cars (id, owner_id, plate, transmission, powertrain, model_id)"
                        + " SELECT ?, id, ?, 'MANUAL', 'GASOLINE', ? FROM users WHERE email = ?",
                id, plate, modelId(model), OWNER);
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, check_in_time, check_out_time, kind)"
                        + " VALUES (?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, 'Belgrano', TIME '10:00:00',"
                        + " TIME '18:00:00', 'offered')",
                id, Date.valueOf(LocalDate.now()), Date.valueOf(LocalDate.now().plusMonths(2)), dayPrice);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
