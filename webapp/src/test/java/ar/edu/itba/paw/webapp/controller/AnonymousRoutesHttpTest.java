package ar.edu.itba.paw.webapp.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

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
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.web.context.WebApplicationContext;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;

/**
 * Every route Jersey serves, called without a session through the real filters: only an exact list answers
 * something other than 401. A public endpoint goes in {@code WebAuthConfig} and in {@link #PUBLIC_ROUTES}.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class AnonymousRoutesHttpTest {

    private static final String EMAIL = "anonymous-routes@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String NEW_PASSWORD = "brand-new-pass-34";

    private static final Set<String> PUBLIC_ROUTES = Set.of(
            "GET / " + VndMediaType.API_V1_JSON,
            "GET /config " + VndMediaType.CLIENT_CONFIG_V1_JSON,
            "GET /brands " + VndMediaType.BRAND_LIST_V1_JSON,
            "GET /brands/{id} " + VndMediaType.BRAND_V1_JSON,
            "GET /cars " + VndMediaType.CAR_SUMMARY_LIST_V1_JSON,
            "GET /cars/{id} " + VndMediaType.CAR_SUMMARY_V1_JSON,
            "GET /cars/{id} " + VndMediaType.CAR_V1_JSON,
            "GET /cars/{id}/availabilities " + VndMediaType.AVAILABILITY_LIST_V1_JSON,
            "GET /cars/{id}/availabilities/{availabilityId} " + VndMediaType.AVAILABILITY_V1_JSON,
            "GET /cars/{id}/bookable-segments " + VndMediaType.BOOKABLE_SEGMENT_LIST_V1_JSON,
            "GET /cars/{id}/pictures " + VndMediaType.PICTURE_LIST_V1_JSON,
            "GET /cars/{id}/pictures/{pictureId} image/gif",
            "GET /cars/{id}/pictures/{pictureId} image/jpeg",
            "GET /cars/{id}/pictures/{pictureId} image/png",
            "GET /cars/{id}/pictures/{pictureId} image/webp",
            "GET /cars/{id}/pictures/{pictureId} video/mp4",
            "GET /cars/{id}/pictures/{pictureId} video/quicktime",
            "GET /cars/{id}/pictures/{pictureId} video/webm",
            "GET /cars/{id}/pictures/{pictureId} " + VndMediaType.PICTURE_V1_JSON,
            "GET /brands/{id}/models " + VndMediaType.MODEL_LIST_V1_JSON,
            "GET /brands/{id}/models/{modelId} " + VndMediaType.MODEL_V1_JSON,
            "GET /brands/{id}/models/{modelId}/price-insight " + VndMediaType.PRICE_MARKET_INSIGHT_V1_JSON,
            "GET /neighborhoods " + VndMediaType.NEIGHBORHOOD_LIST_V1_JSON,
            "GET /neighborhoods/{id} " + VndMediaType.NEIGHBORHOOD_V1_JSON,
            "GET /reviews " + VndMediaType.REVIEW_LIST_V1_JSON,
            "GET /reviews/{reviewId} " + VndMediaType.REVIEW_V1_JSON,
            "GET /reviews/{reviewId}/image image/gif",
            "GET /reviews/{reviewId}/image image/jpeg",
            "GET /reviews/{reviewId}/image image/png",
            "GET /reviews/{reviewId}/image image/webp",
            "GET /users/{id} " + VndMediaType.USER_V1_JSON,
            "GET /users/{id}/profile-picture image/gif",
            "GET /users/{id}/profile-picture image/jpeg",
            "GET /users/{id}/profile-picture image/png",
            "GET /users/{id}/profile-picture image/webp",
            "POST /users");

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
                EMAIL, passwordEncoder.encode(PASSWORD));
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Sweep', TRUE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Anonymous', TRUE, 'SEDAN' FROM car_brands WHERE name = 'Sweep'");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, model_id)"
                        + " SELECT u.id, 'ANO001', 'MANUAL', 'GASOLINE', m.id FROM users u, car_models m"
                        + " WHERE u.email = ? AND m.name = 'Anonymous'",
                EMAIL);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "password_reset_codes", "email_verification_codes",
                "otp_attempt_windows", "cars", "car_models", "car_brands", "users");
    }

    @Test
    void testOnlyThePublicRoutesAnswerWithoutASession() throws Exception {
        // 1.Arrange — a verified account with a car of its own

        // 2.Act
        final Set<String> answered = answeredWithoutASession();

        // 3.Assert
        assertEquals(new TreeSet<>(PUBLIC_ROUTES), answered);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/reservations;x=1", "/reservations/1;x=1"})
    void testAPathWithMatrixParametersIsNeverServedWithoutASession(final String path) throws Exception {
        // 1.Arrange — Jersey drops the matrix parameters and would route these to a private collection or member

        // 2.Act
        final boolean served = servedWithoutASession(path);

        // 3.Assert
        assertFalse(served);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/brands", "/cars", "/users/{id}"})
    void testAHeadOfAPublicReadAnswersWithoutASessionLikeItsGet(final String template) throws Exception {
        // 1.Arrange — a verified account with a car of its own
        final String path = template.replace("{id}", Long.toString(userId()));

        // 2.Act
        final MockHttpServletResponse head = api.send("HEAD", path, null, null, null, null);

        // 3.Assert
        assertEquals(api.get(path, null, null).getStatus(), head.getStatus());
    }

    @Test
    void testAnEscapedPathAsksForASession() throws Exception {
        // 1.Arrange — the escape spells /reservations; a container decodes the servlet path, not the URI

        // 2.Act
        final MockHttpServletResponse response = api.get("/%72eservations", VndMediaType.RESERVATION_V1_JSON,
                null, request -> request.setServletPath("/api/reservations"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testTheUserLookupByEmailAsksForASession() throws Exception {
        // 1.Arrange — the lookup is the admin roster's: it never tells a stranger whether an email has an account

        // 2.Act
        final MockHttpServletResponse response = api.get("/users", VndMediaType.USER_PRIVATE_LIST_V1_JSON, null,
                request -> request.setQueryString("email=" + EMAIL));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {VndMediaType.USER_PASSWORD_RESET_V1_JSON, VndMediaType.USER_VERIFICATION_CODE_V1_JSON})
    void testTheTwoCodeRequestsNeedNoSession(final String type) throws Exception {
        // 1.Arrange — the verified account of setUp

        // 2.Act
        final MockHttpServletResponse response = postCodeRequest(type, EMAIL);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {VndMediaType.USER_PASSWORD_RESET_V1_JSON, VndMediaType.USER_VERIFICATION_CODE_V1_JSON})
    void testACodeRequestForAnUnknownEmailAnswersTheSame(final String type) throws Exception {
        // 1.Arrange — nobody has that email

        // 2.Act
        final MockHttpServletResponse response = postCodeRequest(type, "nobody@example.com");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"password\": null}", "{\"emailVerified\": false}"})
    void testTheOldAnonymousCodeRequestsAreUnauthorized(final String body) throws Exception {
        // 1.Arrange — the codes are asked for with POST /users now

        // 2.Act
        final MockHttpServletResponse response = patchWithoutASession(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{\"about\": \"Hello\"}",
        "{\"role\": \"admin\"}",
        "{\"currentPassword\": \"" + PASSWORD + "\", \"password\": \"" + NEW_PASSWORD
                + "\", \"passwordConfirm\": \"" + NEW_PASSWORD + "\"}"
    })
    void testAnyOtherAnonymousPatchIsUnauthorizedAndChangesNothing(final String body) throws Exception {
        // 1.Arrange
        final Map<String, Object> before = accountRow();

        // 2.Act
        final MockHttpServletResponse response = patchWithoutASession(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals(before, accountRow());
    }

    @ParameterizedTest
    @CsvSource({
        "/brands, validated, false",
        "/brands/, validated, false",
        "/brands, pendingModels, true",
        "/brands/, pendingModels, true",
        "/brands/1/models, validated, false",
        "/brands/1/models/, validated, false"})
    void testThePendingCatalogQueueAsksForASession(final String path, final String param, final String value)
            throws Exception {
        // 1.Arrange — the moderation queue is admin-only, also with the trailing slash the public reads allow
        final String accept =
                path.contains("models") ? VndMediaType.MODEL_LIST_V1_JSON : VndMediaType.BRAND_LIST_V1_JSON;

        // 2.Act
        final MockHttpServletResponse response = api.get(path, accept, null, request -> {
            request.setQueryString(param + "=" + value);
            request.setParameter(param, value);
        });

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testTheOwnerFilterTakesTheUserUrn() throws Exception {
        // 1.Arrange — the account of setUp owns one car
        final String ownerUri = "http://localhost/api/users/" + userId();

        // 2.Act
        final MockHttpServletResponse response = api.get("/cars", VndMediaType.CAR_SUMMARY_LIST_V1_JSON, null, request -> {
            request.setQueryString("owner=" + ownerUri);
            request.setParameter("owner", ownerUri);
        });

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("1", response.getHeader("X-Total-Count"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"status=paused", "favoriteOf=/users/1"})
    void testTheRestrictedCarFiltersAskForASession(final String query) throws Exception {
        // 1.Arrange — the admin catalog and someone's favorites, checked by @PreAuthorize on the query
        final String[] pair = query.split("=", 2);

        // 2.Act
        final MockHttpServletResponse response = api.get("/cars", VndMediaType.CAR_SUMMARY_LIST_V1_JSON, null, request -> {
            request.setQueryString(query);
            request.setParameter(pair[0], pair[1]);
        });

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testAFilterUrnOfAnotherCollectionIsABadRequest() throws Exception {
        // 1.Arrange — a car URN where the owner's user URN goes
        final String carUri = "/cars/" + carId();

        // 2.Act
        final MockHttpServletResponse response = api.get("/cars", VndMediaType.CAR_SUMMARY_LIST_V1_JSON, null, request -> {
            request.setQueryString("owner=" + carUri);
            request.setParameter("owner", carUri);
        });

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testAPendingBrandIsNotFoundWithoutASession() throws Exception {
        // 1.Arrange — a brand proposed while publishing a car, not yet validated
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Pending', FALSE)");
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = 'Pending'", Long.class);

        // 2.Act
        final MockHttpServletResponse response = api.get("/brands/" + brandId, VndMediaType.BRAND_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAPendingModelIsNotFoundWithoutASession() throws Exception {
        // 1.Arrange — a model proposed under the validated brand of setUp
        jdbcTemplate.update("INSERT INTO car_models (brand_id, name, validated, type)"
                + " SELECT id, 'Pending', FALSE, 'SEDAN' FROM car_brands WHERE name = 'Sweep'");
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = 'Pending'", Long.class);

        // 2.Act
        final long brandId = jdbcTemplate.queryForObject("SELECT id FROM car_brands", Long.class);
        final MockHttpServletResponse response =
                api.get("/brands/" + brandId + "/models/" + modelId, VndMediaType.MODEL_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    /** A body Jersey cannot read gets a 415 before any code asks who is calling, so an open write shows. */
    private Set<String> answeredWithoutASession() throws Exception {
        final Set<String> answered = new TreeSet<>();
        for (final ApiHttpClient.ServedMethod method : api.servedMethods()) {
            final String path = concretePath(method.template());
            final boolean read = "GET".equals(method.verb());
            final boolean write = !read && !"DELETE".equals(method.verb());
            final List<String> accepts = read && !method.representations().isEmpty()
                    ? method.representations()
                    : Collections.singletonList(null);
            for (final String accept : accepts) {
                final int status = api.send(method.verb(), path, write ? "text/plain" : null, write ? "x" : null,
                        accept, null).getStatus();
                final String route = method.verb() + " " + method.template() + (accept == null ? "" : " " + accept);
                if (status >= 500) {
                    answered.add(route + " -> " + status);
                } else if (status != HttpServletResponse.SC_UNAUTHORIZED
                        && status != HttpServletResponse.SC_NOT_ACCEPTABLE) {
                    answered.add(route);
                }
            }
        }
        return answered;
    }

    private String concretePath(final String template) {
        final String id = template.startsWith("/users/") ? String.valueOf(userId())
                : template.startsWith("/cars/") ? String.valueOf(carId())
                : "1";
        return template.replace("{id}", id).replaceAll("\\{[^/}]+}", "1");
    }

    /** The firewall of the chain rejects some of these paths by throwing instead of answering. */
    private boolean servedWithoutASession(final String path) throws Exception {
        try {
            final int status = api.get(path, VndMediaType.RESERVATION_V1_JSON, null).getStatus();
            return status >= 200 && status < 300;
        } catch (final RequestRejectedException rejected) {
            return false;
        }
    }

    private MockHttpServletResponse postCodeRequest(final String type, final String email) throws Exception {
        return api.post("/users", type, "{\"email\": \"" + email + "\"}", null, null);
    }

    private MockHttpServletResponse patchWithoutASession(final String body) throws Exception {
        return api.patch("/users/" + userId(), VndMediaType.USER_PRIVATE_V1_JSON, body, VndMediaType.USER_PRIVATE_V1_JSON, null);
    }

    private Map<String, Object> accountRow() {
        return jdbcTemplate.queryForMap("SELECT * FROM users WHERE email = ?", EMAIL);
    }

    private long userId() {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, EMAIL);
    }

    private long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = 'ANO001'", Long.class);
    }
}
