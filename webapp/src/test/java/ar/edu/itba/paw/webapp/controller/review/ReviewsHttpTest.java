package ar.edu.itba.paw.webapp.controller.review;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;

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

/**
 * {@code GET /reviews} through the real servlet and security filters: public branches return only
 * rated reviews identically for every caller, while {@code ?reservation=} is restricted to
 * participants and admins and paginated with {@code Link} and {@code X-Total-Count}.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReviewsHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String OWNER = "reviews-owner@example.com";
    private static final String RIDER = "reviews-rider@example.com";
    private static final String STRANGER = "reviews-stranger@example.com";
    private static final String ADMIN = "reviews-admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String BOUNDARY = "review";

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
    private long ownerId;
    private long carId;
    private long firstReservationId;
    private long secondReservationId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        ownerId = insertAccount(OWNER, "USER");
        final long riderId = insertAccount(RIDER, "USER");
        insertAccount(STRANGER, "USER");
        insertAccount(ADMIN, "ADMIN");
        carId = insertCar(ownerId, "REVHTTP1");
        final OffsetDateTime t = OffsetDateTime.parse("2026-07-01T12:00:00Z");
        firstReservationId = insertFinishedReservation(carId, riderId, t.minusDays(5));
        secondReservationId = insertFinishedReservation(carId, riderId, t.minusDays(10));
        // Rated rider review + omitted owner review on reservation 1; omitted rider review on reservation 2.
        insertReview(firstReservationId, true, carId, 5, "Great car", t);
        insertReview(firstReservationId, false, carId, null, null, t.plusHours(1));
        insertReview(secondReservationId, true, carId, null, null, t.plusHours(2));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reviews", "reservations", "cars", "car_models", "car_brands", "users");
    }

    @Test
    void testCarReviewsReturnIdenticalListAndCountForAnonymousAndParticipants() throws Exception {
        // 1.Arrange
        final String query = "car=/api/cars/" + carId;

        // 2.Act
        final MockHttpServletResponse anon = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, null,
                request -> request.setQueryString(query));
        final MockHttpServletResponse rider = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, basic(RIDER),
                request -> request.setQueryString(query));
        final MockHttpServletResponse owner = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, basic(OWNER),
                request -> request.setQueryString(query));
        final MockHttpServletResponse stranger = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, basic(STRANGER),
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, anon.getStatus());
        assertEquals("1", anon.getHeader("X-Total-Count"));
        assertEquals("1", rider.getHeader("X-Total-Count"));
        assertEquals("1", owner.getHeader("X-Total-Count"));
        assertEquals("1", stranger.getHeader("X-Total-Count"));
        final String expectedBody = anon.getContentAsString();
        assertEquals(expectedBody, rider.getContentAsString());
        assertEquals(expectedBody, owner.getContentAsString());
        assertEquals(expectedBody, stranger.getContentAsString());
        assertEquals(1, json(anon).size());
    }

    @Test
    void testPublicReviewsExcludeOmittedReviewsAndMatchTotalCount() throws Exception {
        // 1.Arrange — 1 rated review and 2 omitted reviews

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("1", response.getHeader("X-Total-Count"));
        final JsonNode items = json(response);
        assertEquals(1, items.size());
        assertEquals(5, items.get(0).path("rating").asInt());
    }

    @Test
    void testRecipientReviewsExcludeOmittedReviewsAndMatchTotalCount() throws Exception {
        // 1.Arrange
        final String query = "recipient=/api/users/" + ownerId;

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, null,
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("1", response.getHeader("X-Total-Count"));
        assertEquals(1, json(response).size());
    }

    @Test
    void testTwoFiltersAreNamedInTheError() throws Exception {
        // 1.Arrange
        final String query = "car=/api/cars/" + carId + "&recipient=/api/users/" + ownerId;

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, null,
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(Set.of("car", "recipient"), Set.copyOf(json(response).path("errors").findValuesAsText("field")));
    }

    @ParameterizedTest
    @CsvSource({"owner, " + HttpServletResponse.SC_OK, "rider, " + HttpServletResponse.SC_NO_CONTENT})
    void testTheRecipientRolePicksOneSideOfTheReviews(final String role, final int status) throws Exception {
        // 1.Arrange — the owner only has a rated review as owner
        final String query = "recipient=/api/users/" + ownerId + "&recipientRole=" + role;

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, null,
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(status, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"recipientRole=owner", "recipient=/api/users/1&recipientRole=admin"})
    void testARecipientRoleWithoutRecipientOrUnknownIsABadRequest(final String query) throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, null,
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/image"})
    void testAnOmittedReviewNeedsASession(final String subresource) throws Exception {
        // 1.Arrange
        final String path = "/reviews/" + reviewId(firstReservationId, false) + subresource;

        // 2.Act
        final MockHttpServletResponse response = api.get(path, "*/*", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/image"})
    void testAnOmittedReviewIsForbiddenToAStranger(final String subresource) throws Exception {
        // 1.Arrange
        final String path = "/reviews/" + reviewId(firstReservationId, false) + subresource;

        // 2.Act
        final MockHttpServletResponse response = api.get(path, "*/*", basic(STRANGER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {RIDER, OWNER, ADMIN})
    void testAnOmittedReviewIsAnsweredToTheParticipantsAndAnAdmin(final String viewer) throws Exception {
        // 1.Arrange
        final String path = "/reviews/" + reviewId(firstReservationId, false);

        // 2.Act
        final MockHttpServletResponse response = api.get(path, VndMediaType.REVIEW_V1_JSON, basic(viewer));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @ParameterizedTest
    @CsvSource({"true, " + OWNER, "false, " + RIDER})
    void testAReviewLinksWhoReceivedIt(final boolean madeByRider, final String recipient) throws Exception {
        // 1.Arrange
        final String path = "/reviews/" + reviewId(firstReservationId, madeByRider);
        final long recipientId =
                jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, recipient);

        // 2.Act
        final MockHttpServletResponse response = api.get(path, VndMediaType.REVIEW_V1_JSON, basic(RIDER));

        // 3.Assert
        final String link = json(response).path("links").path("recipient").asText();
        assertTrue(link.endsWith("/api/users/" + recipientId), link);
    }

    @Test
    void testAReviewThatDoesNotExistIsNotFound() throws Exception {
        // 1.Arrange — no review has this id

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews/999999", VndMediaType.REVIEW_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testTheImageOfAReviewIsNotAnsweredAsJson() throws Exception {
        // 1.Arrange — a rated review, visible to anyone
        final String path = "/reviews/" + reviewId(firstReservationId, true) + "/image";

        // 2.Act
        final MockHttpServletResponse response = api.get(path, VndMediaType.REVIEW_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @Test
    void testReservationReviewsAreUnauthorizedWithoutSession() throws Exception {
        // 1.Arrange
        final String query = "reservation=/api/reservations/" + firstReservationId;

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, null,
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertNotNull(response.getHeader("WWW-Authenticate"));
    }

    @Test
    void testReservationReviewsAreForbiddenToNonParticipants() throws Exception {
        // 1.Arrange
        final String query = "reservation=/api/reservations/" + firstReservationId;

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, basic(STRANGER),
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testReservationReviewsReturnIdenticalItemsAndCountToParticipantsAndAdmin() throws Exception {
        // 1.Arrange
        final String query = "reservation=/api/reservations/" + firstReservationId;

        // 2.Act
        final MockHttpServletResponse rider = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, basic(RIDER),
                request -> request.setQueryString(query));
        final MockHttpServletResponse owner = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, basic(OWNER),
                request -> request.setQueryString(query));
        final MockHttpServletResponse admin = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, basic(ADMIN),
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, rider.getStatus());
        assertEquals("2", rider.getHeader("X-Total-Count"));
        assertEquals("2", owner.getHeader("X-Total-Count"));
        assertEquals("2", admin.getHeader("X-Total-Count"));
        assertEquals(rider.getContentAsString(), owner.getContentAsString());
        assertEquals(rider.getContentAsString(), admin.getContentAsString());
        assertEquals(2, json(rider).size());
        assertNotNull(rider.getHeader("Link"));
    }

    @Test
    void testReservationReviewsPaginateWithLimitAndNextLink() throws Exception {
        // 1.Arrange
        final String query = "reservation=/api/reservations/" + firstReservationId + "&page=1&pageSize=1";

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews", VndMediaType.REVIEW_LIST_V1_JSON, basic(RIDER),
                request -> request.setQueryString(query));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("2", response.getHeader("X-Total-Count"));
        assertEquals(1, json(response).size());
        final String linkHeaders = String.join(", ", response.getHeaders("Link"));
        assertTrue(linkHeaders.contains("rel=\"next\""), linkHeaders);
    }

    @ParameterizedTest
    @ValueSource(strings = {STRANGER, ADMIN})
    void testOnlyAParticipantReviewsAReservation(final String author) throws Exception {
        // 1.Arrange — neither the rider nor the owner of the reservation

        // 2.Act
        final MockHttpServletResponse response = review(author, secondReservationId);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "reviews", "reservation_id = " + secondReservationId));
    }

    @Test
    void testAParticipantReviewsTheirReservation() throws Exception {
        // 1.Arrange — a rental that ended yesterday, still inside the window to review it
        final long reservationId = insertFinishedReservation(
                carId, jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, RIDER),
                OffsetDateTime.now(ZoneOffset.UTC).minusDays(1));

        // 2.Act
        final MockHttpServletResponse response = review(OWNER, reservationId);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        final Long reviewId = jdbcTemplate.queryForObject(
                "SELECT id FROM reviews WHERE reservation_id = ? AND made_by_rider = FALSE",
                Long.class, reservationId);
        assertTrue(response.getHeader("Location").endsWith("/reviews/" + reviewId), response.getHeader("Location"));
    }

    @Test
    void testASecondReviewOfTheSameSideIsAConflict() throws Exception {
        // 1.Arrange — a rental that ended yesterday and that the owner already reviewed
        final long reservationId = insertFinishedReservation(
                carId, jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, RIDER),
                OffsetDateTime.now(ZoneOffset.UTC).minusDays(1));
        insertReview(reservationId, false, carId, 4, "Careful driver", OffsetDateTime.now(ZoneOffset.UTC));

        // 2.Act
        final MockHttpServletResponse response = review(OWNER, reservationId);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertTrue(response.getContentAsString().contains("review.alreadySubmitted"), response.getContentAsString());
    }

    @Test
    void testReviewingAReservationThatDoesNotExistIsNotFound() throws Exception {
        // 1.Arrange
        final long missingId = secondReservationId + 1000;

        // 2.Act
        final MockHttpServletResponse response = review(RIDER, missingId);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAReviewWithoutItsReservationIsABadRequestOnThatField() throws Exception {
        // 1.Arrange
        final String body = formField("rating", "5");

        // 2.Act
        final MockHttpServletResponse response = post(RIDER, body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertTrue(response.getContentAsString().contains("\"field\":\"reservationUri\""),
                response.getContentAsString());
    }

    @Test
    void testATooLongCommentNamesTheLimit() throws Exception {
        // 1.Arrange - one character more than the 200 allowed
        final String body = formField("reservationUri", "/paw-2026a-08/api/reservations/" + secondReservationId)
                + formField("rating", "5") + formField("comment", "a".repeat(201));

        // 2.Act
        final MockHttpServletResponse response = post(RIDER, body);

        // 3.Assert
        final JsonNode error = json(response).path("errors").get(0);
        assertEquals("comment", error.path("field").asText());
        assertTrue(error.path("message").asText().contains("200"), error.toString());
    }

    @Test
    void testARatingOutOfRangeIsAnErrorOnTheRating() throws Exception {
        // 1.Arrange
        final String body = formField("reservationUri", "/paw-2026a-08/api/reservations/" + secondReservationId)
                + formField("rating", "9");

        // 2.Act
        final MockHttpServletResponse response = post(RIDER, body);

        // 3.Assert
        final JsonNode error = json(response).path("errors").get(0);
        assertEquals("rating", error.path("field").asText());
        assertTrue(error.path("message").asText().contains("5"), error.toString());
    }

    @Test
    void testTheReviewsOfAReservationThatDoesNotExistAreNotFound() throws Exception {
        // 1.Arrange
        final long missingId = secondReservationId + 1000;

        // 2.Act
        final MockHttpServletResponse response = api.get("/reviews?reservation=/api/reservations/" + missingId,
                VndMediaType.REVIEW_LIST_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus(), response.getContentAsString());
    }

    private MockHttpServletResponse review(final String author, final long reservationId) throws Exception {
        return post(author, formField("reservationUri", "/paw-2026a-08/api/reservations/" + reservationId)
                + formField("rating", "5"));
    }

    private MockHttpServletResponse post(final String author, final String fields) throws Exception {
        return api.post("/reviews", "multipart/form-data; boundary=" + BOUNDARY, fields + "--" + BOUNDARY + "--\r\n",
                VndMediaType.REVIEW_V1_JSON, basic(author));
    }

    private static String formField(final String name, final String value) {
        return "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n";
    }

    private long insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private long insertCar(final long ownerId, final String plate) {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('ReviewBrand', TRUE)");
        final long brandId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_brands WHERE name = 'ReviewBrand'", Long.class);
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type) VALUES (?, 'ReviewModel', TRUE, 'SEDAN')",
                brandId);
        final long modelId = jdbcTemplate.queryForObject(
                "SELECT id FROM car_models WHERE name = 'ReviewModel'", Long.class);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, model_id, plate, transmission, powertrain, status, minimum_rental_days)"
                        + " VALUES (?, ?, ?, 'MANUAL', 'GASOLINE', 'active', 1)",
                ownerId, modelId, plate);
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private long insertFinishedReservation(final long carId, final long riderId, final OffsetDateTime endDate) {
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, total_price, created_at, updated_at, car_returned)"
                        + " VALUES (?, ?, ?, ?, 'finished', 100.00, ?, ?, TRUE)",
                riderId, carId,
                Timestamp.from(endDate.minusDays(2).toInstant()),
                Timestamp.from(endDate.toInstant()),
                Timestamp.from(endDate.minusDays(3).toInstant()),
                Timestamp.from(endDate.toInstant()));
        return jdbcTemplate.queryForObject("SELECT MAX(id) FROM reservations", Long.class);
    }

    private long reviewId(final long reservationId, final boolean madeByRider) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM reviews WHERE reservation_id = ? AND made_by_rider = ?",
                Long.class, reservationId, madeByRider);
    }

    private void insertReview(
            final long reservationId,
            final boolean madeByRider,
            final long carId,
            final Integer rating,
            final String comment,
            final OffsetDateTime createdAt) {
        jdbcTemplate.update(
                "INSERT INTO reviews (reservation_id, made_by_rider, car_id, created_at, rating, comment)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                reservationId, madeByRider, carId, Timestamp.from(createdAt.toInstant()), rating, comment);
    }

    private static String basic(final String email) {
        return ApiHttpClient.basic(email, PASSWORD);
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
