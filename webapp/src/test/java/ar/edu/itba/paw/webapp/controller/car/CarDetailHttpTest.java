package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.charset.StandardCharsets;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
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
import com.fasterxml.jackson.databind.node.ObjectNode;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** The public and the private detail of the same car. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarDetailHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OWNER = "detail-owner@example.com";
    private static final String OTHER_USER = "detail-other@example.com";
    private static final String ADMIN = "detail-admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PLATE = "DTL001";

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
        insertAccount(OTHER_USER, "USER");
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Detail', TRUE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Shown', TRUE, 'SEDAN' FROM car_brands WHERE name = 'Detail'");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, model_id, minimum_rental_days)"
                        + " SELECT u.id, ?, 'MANUAL', 'GASOLINE', m.id, 3 FROM users u, car_models m"
                        + " WHERE u.email = ? AND m.name = 'Shown'",
                PLATE, OWNER);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "cars", "car_models", "car_brands", "users");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {OWNER, ADMIN})
    void testThePublicDetailHasNoPlateWhoeverAsks(final String email) throws Exception {
        // 1.Arrange — an anonymous visitor, the owner and an admin

        // 2.Act
        final MockHttpServletResponse response = getCar(VndMediaType.CAR_V1_JSON, email);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertFalse(body(response).has("plate"), response.getContentAsString());
    }

    @ParameterizedTest
    @ValueSource(strings = {OWNER, ADMIN})
    void testThePrivateDetailIsThePublicOnePlusThePlate(final String email) throws Exception {
        // 1.Arrange
        final ObjectNode expected = (ObjectNode) body(getCar(VndMediaType.CAR_V1_JSON, null));
        expected.put("plate", PLATE);

        // 2.Act
        final MockHttpServletResponse response = getCar(VndMediaType.CAR_PRIVATE_V1_JSON, email);

        // 3.Assert
        assertEquals(expected, body(response));
    }

    @Test
    void testAnotherUserIsForbiddenThePrivateDetail() throws Exception {
        // 1.Arrange — a user who neither owns the car nor is an admin

        // 2.Act
        final MockHttpServletResponse response = getCar(VndMediaType.CAR_PRIVATE_V1_JSON, OTHER_USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "",
            "*/*",
            "application/*",
            VndMediaType.CAR_PRIVATE_V1_JSON + ", " + VndMediaType.CAR_SUMMARY_V1_JSON + ", " + VndMediaType.CAR_V1_JSON,
            VndMediaType.CAR_PRIVATE_V1_JSON + ";q=0.5, " + VndMediaType.CAR_V1_JSON
    })
    void testWithoutAPreferenceForAnotherTypeThePublicDetailIsServed(final String accept) throws Exception {
        // 1.Arrange — another user, who may not see the private detail

        // 2.Act
        final MockHttpServletResponse response = getCar(accept, OTHER_USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.CAR_V1_JSON, response.getContentType());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            VndMediaType.CAR_PRIVATE_V1_JSON + ", " + VndMediaType.CAR_V1_JSON + ";q=0.5|"
                    + VndMediaType.CAR_PRIVATE_V1_JSON,
            VndMediaType.CAR_PRIVATE_V1_JSON + ", */*;q=0.1|" + VndMediaType.CAR_PRIVATE_V1_JSON,
            VndMediaType.CAR_SUMMARY_V1_JSON + ", " + VndMediaType.CAR_V1_JSON + ";q=0.5|"
                    + VndMediaType.CAR_SUMMARY_V1_JSON,
            VndMediaType.CAR_SUMMARY_V1_JSON + ";q=0.4, " + VndMediaType.CAR_PRIVATE_V1_JSON + ";q=0.9|"
                    + VndMediaType.CAR_PRIVATE_V1_JSON
    })
    void testThePreferredTypeIsServed(final String accept, final String served) throws Exception {
        // 1.Arrange — the owner, who may see the three types

        // 2.Act
        final MockHttpServletResponse response = getCar(accept, OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(served, response.getContentType());
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/pdf", "application/json", VndMediaType.MODEL_V1_JSON})
    void testAClientThatAcceptsNoTypeOfACarIsNotAcceptable(final String accept) throws Exception {
        // 1.Arrange — the owner's active car

        // 2.Act
        final MockHttpServletResponse response = getCar(accept, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"If-None-Match", "If-Match"})
    void testAnUnreadableConditionIsABadRequest(final String header) throws Exception {
        // 1.Arrange - an entity tag without its quotes
        final long carId = jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, PLATE);

        // 2.Act
        final MockHttpServletResponse response = api.get("/cars/" + carId, VndMediaType.CAR_V1_JSON, null,
                request -> request.addHeader(header, "abc"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus(), response.getContentAsString());
        assertEquals("error.invalidRequestParameter", body(response).path("code").asText());
    }

    @Test
    void testAnUnreadableAcceptIsAnErrorOfTheApi() throws Exception {
        // 1.Arrange - no media type at all

        // 2.Act
        final MockHttpServletResponse response = getCar("8JF>[R(Hqo", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus(), response.getContentAsString());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType().split(";")[0]);
        assertEquals("error.invalidRequestParameter", body(response).path("code").asText());
    }

    private MockHttpServletResponse getCar(final String accept, final String email) throws Exception {
        final long carId = jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, PLATE);
        return api.get("/cars/" + carId, accept, email == null ? null : ApiHttpClient.basic(email, PASSWORD));
    }

    private static JsonNode body(final MockHttpServletResponse response) throws Exception {
        return JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
