package ar.edu.itba.paw.webapp.controller.catalog;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

/** {@code GET /brands}: one URL gives one list, whoever asks. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class BrandListHttpTest {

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

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(USER, "USER");
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Approved', TRUE)");
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Proposed', FALSE)");
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "car_brands", "users");
    }

    @ParameterizedTest
    @ValueSource(strings = {USER, ADMIN})
    void testWithoutTheParamASignedInUserGetsTheSameListAsAnAnonymousOne(final String email) throws Exception {
        // 1.Arrange
        final String anonymousList = list("", null).getContentAsString(StandardCharsets.UTF_8);

        // 2.Act
        final MockHttpServletResponse response = list("", email);

        // 3.Assert
        assertEquals(anonymousList, response.getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void testWithoutTheParamTheListHasOnlyTheValidatedBrands() throws Exception {
        // 1.Arrange — a validated brand and a pending one

        // 2.Act
        final MockHttpServletResponse response = list("", ADMIN);

        // 3.Assert
        assertEquals(List.of("Approved"), names(response));
    }

    @Test
    void testAnAdminGetsThePendingBrandsByAskingForThem() throws Exception {
        // 1.Arrange — a validated brand and a pending one

        // 2.Act
        final MockHttpServletResponse response = list("false", ADMIN);

        // 3.Assert
        assertEquals(List.of("Proposed"), names(response));
    }

    @Test
    void testAnotherUserCannotAskForThePendingBrands() throws Exception {
        // 1.Arrange — a validated brand and a pending one

        // 2.Act
        final MockHttpServletResponse response = list("false", USER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAValidatedThatIsNeitherTrueNorFalseIsABadRequest() throws Exception {
        // 1.Arrange — an admin, who may ask for the pending brands

        // 2.Act
        final MockHttpServletResponse response = list("maybe", ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    /** {@code signedInAs} null asks without a session; an empty {@code validated} leaves the param out. */
    private MockHttpServletResponse list(final String validated, final String signedInAs) throws Exception {
        return api.get(
                "/brands",
                VndMediaType.BRAND_LIST_V1_JSON,
                signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD),
                request -> {
                    if (!validated.isEmpty()) {
                        request.setQueryString("validated=" + validated);
                        request.setParameter("validated", validated);
                    }
                });
    }

    private static List<String> names(final MockHttpServletResponse response) throws Exception {
        final JsonNode brands = JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        return StreamSupport.stream(brands.spliterator(), false).map(brand -> brand.get("name").asText()).toList();
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
