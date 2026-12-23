package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

/** {@code GET /cars?owner=<URN>}: one URL gives one list, whoever asks. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class OwnerCarsHttpTest {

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
        insertCar("ACT001", "active");
        insertCar("PAU001", "paused");
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "cars", "users");
    }

    @ParameterizedTest
    @ValueSource(strings = {OWNER, STRANGER, ADMIN})
    void testWithoutAStatusASignedInUserGetsTheSameListAsAnAnonymousOne(final String email) throws Exception {
        // 1.Arrange
        final String anonymousList = list("", null).getContentAsString(StandardCharsets.UTF_8);

        // 2.Act
        final MockHttpServletResponse response = list("", email);

        // 3.Assert
        assertEquals(anonymousList, response.getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void testWithoutAStatusTheListHasOnlyTheActiveCars() throws Exception {
        // 1.Arrange — an active car and a paused one

        // 2.Act
        final MockHttpServletResponse response = list("", OWNER);

        // 3.Assert
        assertEquals(List.of("active"), statuses(response));
    }

    @Test
    void testAnyoneMayAskForTheActiveCars() throws Exception {
        // 1.Arrange — an active car and a paused one

        // 2.Act
        final MockHttpServletResponse response = list("active", null);

        // 3.Assert
        assertEquals(List.of("active"), statuses(response));
    }

    @ParameterizedTest
    @ValueSource(strings = {OWNER, ADMIN})
    void testTheOwnerAndAnAdminGetEveryStatusWithAll(final String email) throws Exception {
        // 1.Arrange — an active car and a paused one

        // 2.Act
        final MockHttpServletResponse response = list("all", email);

        // 3.Assert
        assertEquals(List.of("active", "paused"), statuses(response));
    }

    @ParameterizedTest
    @ValueSource(strings = {"all", "paused"})
    void testAnotherUserCannotAskForTheOtherStatuses(final String status) throws Exception {
        // 1.Arrange — an active car and a paused one

        // 2.Act
        final MockHttpServletResponse response = list(status, STRANGER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testAnotherUserCannotAskForThePrivateType(final boolean ofTheOwner) throws Exception {
        // 1.Arrange — the cars of the owner, and the public search

        // 2.Act
        final MockHttpServletResponse response = listPrivate(ofTheOwner, STRANGER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testThePrivateTypeWithoutASessionIsUnauthorized() throws Exception {
        // 1.Arrange — the public search

        // 2.Act
        final MockHttpServletResponse response = listPrivate(false, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testAnAdminOutsideTheCatalogGetsNoPrivateType() throws Exception {
        // 1.Arrange — the public search, which only has summaries

        // 2.Act
        final MockHttpServletResponse response = listPrivate(false, ADMIN);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @Test
    void testTheActiveCarsOfABlockedOwnerAreNotListed() throws Exception {
        // 1.Arrange
        blockOwner();

        // 2.Act
        final MockHttpServletResponse response = list("", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testTheActiveCarOfABlockedOwnerIsNotFound() throws Exception {
        // 1.Arrange
        blockOwner();

        // 2.Act
        final MockHttpServletResponse response = api.get("/cars/" + carId("ACT001"), VndMediaType.CAR_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    /** {@code signedInAs} null asks without a session; an empty {@code status} leaves the param out. */
    private MockHttpServletResponse list(final String status, final String signedInAs) throws Exception {
        final String owner = "/users/" + idOf(OWNER);
        return api.get(
                "/cars",
                VndMediaType.CAR_SUMMARY_LIST_V1_JSON,
                signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD),
                request -> request.setQueryString("owner=" + URLEncoder.encode(owner, StandardCharsets.UTF_8)
                        + (status.isEmpty() ? "" : "&status=" + status)));
    }

    /** The cars of the owner, or the public search, asked for with the plate. */
    private MockHttpServletResponse listPrivate(final boolean ofTheOwner, final String signedInAs) throws Exception {
        final String owner = URLEncoder.encode("/users/" + idOf(OWNER), StandardCharsets.UTF_8);
        return api.get(
                "/cars",
                VndMediaType.CAR_PRIVATE_LIST_V1_JSON,
                signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD),
                request -> request.setQueryString(ofTheOwner ? "owner=" + owner : null));
    }

    private static List<String> statuses(final MockHttpServletResponse response) throws Exception {
        final JsonNode cars = JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        return StreamSupport.stream(cars.spliterator(), false).map(car -> car.get("status").asText()).sorted().toList();
    }

    private void blockOwner() {
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = 'ADMIN' WHERE email = ?", OWNER);
    }

    private void insertCar(final String plate, final String status) {
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, status)"
                        + " VALUES (?, ?, 'MANUAL', 'GASOLINE', ?)",
                idOf(OWNER), plate, status);
    }

    private long carId(final String plate) {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }
}
