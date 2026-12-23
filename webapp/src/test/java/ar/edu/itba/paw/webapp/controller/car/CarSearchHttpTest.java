package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

/** The query params of {@code GET /cars}: what each one accepts and which ones each listing supports. */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarSearchHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OWNER = "owner@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String OWNER_URN = "{owner}";
    private static final String CAR_URN = "{car}";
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
        insertAccount(ADMIN, "ADMIN");
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Brand S', TRUE)");
        jdbcTemplate.update("INSERT INTO car_models (brand_id, name, validated, type)"
                + " SELECT id, 'Model S', TRUE, 'SEDAN' FROM car_brands WHERE name = 'Brand S'");
        insertCar("ACT001", "active");
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "car_availability", "cars", "users");
        JdbcTestUtils.deleteFromTableWhere(jdbcTemplate, "car_models", "name = 'Model S'");
        JdbcTestUtils.deleteFromTableWhere(jdbcTemplate, "car_brands", "name = 'Brand S'");
    }

    @ParameterizedTest
    @CsvSource({
            "category,spaceship",
            "transmission,telepathic",
            "powertrain,steam",
            "rating,2",
            "rating,OVER_4",
            "priceMarket,bargain"
    })
    void testAnUnknownTokenOfAnEnumFilterIsRejected(final String param, final String token) throws Exception {
        // 1.Arrange — a token the filter does not have

        // 2.Act
        final MockHttpServletResponse response = search(param + "=" + token, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(param, rejectedField(response));
    }

    @ParameterizedTest
    @CsvSource({
            "from=17/12/2026, from",
            "until=2026-02-31, until",
            "from=%2B999999999-01-01, from",
            "priceMin=-1, priceMin",
            "priceMax=-0.01, priceMax",
            "sort=cheapest, sort",
            "priceMin=1e999999, priceMin",
            "priceMin=cheap, priceMin",
            "priceMin=20&priceMax=10, priceMax",
            "flexible=true&flexMonth=2030-13, flexMonth",
            "flexible=true&flexMonth=%2B999999999-01, flexMonth",
            "flexible=true&flexMonth=2030-06&flexDays=0, flexDays",
            "flexible=true&flexMonth=2030-06&flexDays=31, flexDays",
            "page=first, page"
    })
    void testAValueTheSearchCannotUseIsRejected(final String queryString, final String field) throws Exception {
        // 1.Arrange — a query with one value out of place

        // 2.Act
        final MockHttpServletResponse response = search(queryString, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(field, rejectedField(response));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "status=all&status=paused",
            "status=paused&status=all",
            "status=all&status=all"
    })
    void testTheAllStatusCannotBeCombinedWithAnother(final String queryString) throws Exception {
        // 1.Arrange — the admin catalog, the only listing without an owner that takes a status

        // 2.Act
        final MockHttpServletResponse response = search(queryString, emailOf("ADMIN"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("status", rejectedField(response));
    }

    @ParameterizedTest
    @CsvSource({
            "status=all&q=corolla, ADMIN, q",
            "status=active&favoriteOf={owner}, ADMIN, favoriteOf",
            "status=all&sort=name, ADMIN, sort",
            "similarTo={car}&category=suv, , category",
            "similarTo={car}&favoriteOf={owner}, OWNER, favoriteOf",
            "favoriteOf={owner}&priceMin=10, OWNER, priceMin",
            "owner={owner}&similarTo={car}, , similarTo",
            "owner={owner}&from=2030-06-01, , from",
            "owner={owner}&priceMarket=at_market, , priceMarket",
            "owner={owner}&neighborhood=%2Fneighborhoods%2F1, , neighborhood",
            "flexMonth=2030-06, , flexMonth",
            "flexDays=3, , flexDays",
            "flexible=true&flexDays=3, , flexDays",
            "flexible=true&flexMonth=2030-06&from=2030-06-01, , from"
    })
    void testAFilterTheListingDoesNotApplyIsRejected(
            final String queryString, final String account, final String field) throws Exception {
        // 1.Arrange — a listing with one filter it would leave out

        // 2.Act
        final MockHttpServletResponse response = search(queryString, emailOf(account));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(field, rejectedField(response));
    }

    @ParameterizedTest
    @CsvSource({
            "status=all&page=1&pageSize=8, ADMIN, 200",
            "status=all&status=&page=1, ADMIN, 200",
            "status=paused&status=lack_doc&q=, ADMIN, 204",
            "similarTo={car}&pageSize=4, , 204",
            "favoriteOf={owner}&page=1&pageSize=8, OWNER, 204",
            "owner={owner}, , 200",
            "owner={owner}&status=all&page=1&pageSize=12&sort=price_asc, OWNER, 200",
            "flexible=true&flexMonth=2030-06&pageSize=12&sort=recent, , 204",
            "from=2030-06-01&pageSize=12, , 204",
            "until=2030-06-01&pageSize=12, , 204",
            "sort=price_asc&page=1&pageSize=4, , 204"
    })
    void testTheListingsOfTheScreensAreAccepted(
            final String queryString, final String account, final int expectedStatus) throws Exception {
        // 1.Arrange — one active car, without availability

        // 2.Act
        final MockHttpServletResponse response = search(queryString, emailOf(account));

        // 3.Assert
        assertEquals(expectedStatus, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"from=2030-06-05&until=2030-06-05", "from=2030-06-05&until=2030-06-01",
            "from=2020-01-01&until=2020-01-03", "flexible=true",
            "priceMin=0&priceMax=0", "priceMax=1e%2B21", "sort=recent", "category=&rating=&from=&sort=", "status=",
            "similarTo=", "favoriteOf="})
    void testTheEdgesOfARangeAndBlankParamsAreAccepted(final String queryString) throws Exception {
        // 1.Arrange — an active car without any availability

        // 2.Act
        final MockHttpServletResponse response = search(queryString, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testEveryFilterOfTheSearchScreenCanBeCombined() throws Exception {
        // 1.Arrange — an active car without any availability

        // 2.Act
        final MockHttpServletResponse response = search("q=corolla&category=suv&category=sedan&transmission=semi_automatic"
                + "&powertrain=gasoline&priceMin=10&priceMax=20.5&priceMarket=below_market&priceMarket=at_market"
                + "&rating=3&rating=5&neighborhood=%2Fneighborhoods%2F1&from=2030-06-01&until=2030-06-05"
                + "&sort=price_asc&page=1&pageSize=12", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testEveryFilterOfAnOwnersCarsCanBeCombined() throws Exception {
        // 1.Arrange — an active car without a rating

        // 2.Act
        final MockHttpServletResponse response = search("owner=" + OWNER_URN + "&status=active&status=paused&q=corolla"
                + "&category=suv&transmission=manual&powertrain=gasoline&priceMin=10&priceMax=20&rating=4"
                + "&sort=recent&page=1&pageSize=8", OWNER);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testTheSimilarCarsArePagedWithTheirRealTotal() throws Exception {
        // 1.Arrange — five cars like ACT001, one more than the car page shows
        giveAnOfferedPeriod("ACT001");
        for (int i = 1; i <= 5; i++) {
            insertCar("SIM00" + i, "active");
            giveAnOfferedPeriod("SIM00" + i);
        }

        // 2.Act
        final MockHttpServletResponse firstPage = search("similarTo=" + CAR_URN, null);
        final MockHttpServletResponse secondPage = search("similarTo=" + CAR_URN + "&page=2", null);

        // 3.Assert
        assertEquals("5", firstPage.getHeader("X-Total-Count"));
        assertEquals(4, JSON.readTree(firstPage.getContentAsString(StandardCharsets.UTF_8)).size());
        assertEquals(1, JSON.readTree(secondPage.getContentAsString(StandardCharsets.UTF_8)).size());
    }

    @Test
    void testAPagePastTheLastOneSaysWhereTheListEnds() throws Exception {
        // 1.Arrange
        giveAnOfferedPeriod("ACT001");
        insertCar("SIM001", "active");
        giveAnOfferedPeriod("SIM001");

        // 2.Act
        final MockHttpServletResponse response = search("similarTo=" + CAR_URN + "&page=9", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertTrue(response.getHeaders("Link").stream()
                .anyMatch(link -> link.contains("page=1") && link.contains("rel=\"last\"")));
    }

    private void giveAnOfferedPeriod(final String plate) {
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, check_in_time, check_out_time, kind)"
                        + " SELECT id, DATE '2024-01-01', DATE '2090-01-01', created_at, created_at, 100, 'Belgrano',"
                        + " TIME '10:00:00', TIME '20:00:00', 'offered' FROM cars WHERE plate = ?",
                plate);
    }

    private MockHttpServletResponse search(final String queryString, final String signedInAs) throws Exception {
        return api.get(
                "/cars",
                VndMediaType.CAR_SUMMARY_LIST_V1_JSON,
                signedInAs == null ? null : ApiHttpClient.basic(signedInAs, PASSWORD),
                request -> request.setQueryString(queryString
                        .replace(OWNER_URN, urn("users", idOf(OWNER)))
                        .replace(CAR_URN, urn("cars", carId()))));
    }

    private static String emailOf(final String account) {
        if (account == null) {
            return null;
        }
        return "ADMIN".equals(account) ? ADMIN : OWNER;
    }

    private long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = 'ACT001'", Long.class);
    }

    private static String urn(final String collection, final long id) {
        return URLEncoder.encode("/" + collection + "/" + id, StandardCharsets.UTF_8);
    }

    private static String rejectedField(final MockHttpServletResponse response) throws Exception {
        final JsonNode body = JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        return body.get("errors").get(0).get("field").asText();
    }

    private void insertCar(final String plate, final String status) {
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, status, model_id)"
                        + " VALUES (?, ?, 'MANUAL', 'GASOLINE', ?, (SELECT id FROM car_models WHERE name = 'Model S'))",
                idOf(OWNER), plate, status);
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
