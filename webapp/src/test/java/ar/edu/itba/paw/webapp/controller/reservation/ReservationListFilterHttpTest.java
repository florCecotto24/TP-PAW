package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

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

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** {@code GET /reservations} lists the reservations of one rider or one owner, never both at once. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationListFilterHttpTest {

    private static final String USER = "list-filter@example.com";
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
    private String userUrn;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                USER, passwordEncoder.encode(PASSWORD));
        userUrn = "/users/" + jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, USER);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "users");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "rating=2", "priceMin=-5", "priceMax=-5", "priceMin=20&priceMax=10", "priceMin=1e999999",
            "priceMax=1e999999"})
    void testAFilterOutsideTheContractIsABadRequest(final String filter) throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations", VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON, ApiHttpClient.basic(USER, PASSWORD),
                request -> request.setQueryString("rider=" + userUrn + "&" + filter));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(VndMediaType.VALIDATION_ERROR_V1_JSON, response.getContentType());
    }

    @Test
    void testARiderAndAnOwnerAtOnceIsABadRequest() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations", VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON, ApiHttpClient.basic(USER, PASSWORD),
                request -> request.setQueryString("rider=" + userUrn + "&owner=" + userUrn));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("owner", firstErrorField(response));
    }

    @Test
    void testASortTheListDoesNotDocumentIsABadRequestOnSort() throws Exception {
        // 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations", VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON, ApiHttpClient.basic(USER, PASSWORD),
                request -> request.setQueryString("rider=" + userUrn + "&sort=rating_desc"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("sort", firstErrorField(response));
    }

    private static String firstErrorField(final MockHttpServletResponse response) throws IOException {
        return new ObjectMapper().readTree(response.getContentAsString(StandardCharsets.UTF_8))
                .path("errors").path(0).path("field").asText();
    }
}
