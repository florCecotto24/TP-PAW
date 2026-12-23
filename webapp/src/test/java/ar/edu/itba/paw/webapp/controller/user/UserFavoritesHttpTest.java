package ar.edu.itba.paw.webapp.controller.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;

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
 * {@code /users/{id}/favorites}: only the user themselves reads or changes their favorites, through the real
 * filters down to an in-memory database where the rider has one favorite on the owner's car.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class UserFavoritesHttpTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String OWNER = "owner@example.com";
    private static final String RIDER = "rider@example.com";
    private static final String STRANGER = "stranger@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final long MISSING_ID = 999_999L;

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
    private long favoritedCarId;
    private long freeCarId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(OWNER, "USER");
        insertAccount(RIDER, "USER");
        insertAccount(STRANGER, "USER");
        insertAccount(ADMIN, "ADMIN");
        favoritedCarId = insertCar("FAV001");
        freeCarId = insertCar("FAV002");
        jdbcTemplate.update("INSERT INTO fav_cars (car_id, user_id, favorited_at) VALUES (?, ?, ?)",
                favoritedCarId, idOf(RIDER), LocalDateTime.of(2026, 3, 1, 10, 0));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "fav_cars", "cars", "users");
    }

    @Test
    void testTheUserListsTheirFavoritesInTheirVendorMediaType() throws Exception {
        // 1.Arrange — the favorite of setUp

        // 2.Act
        final MockHttpServletResponse response = api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.FAVORITE_LIST_V1_JSON, response.getContentType().split(";")[0]);
        assertEquals("1", response.getHeader("X-Total-Count"));
    }

    @Test
    void testAFavoriteCarriesItsCarItsDateAndItsLinks() throws Exception {
        // 1.Arrange — the favorite of setUp

        // 2.Act
        final JsonNode favorite =
                json(api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON, basic(RIDER))).get(0);

        // 3.Assert
        assertTrue(!favorite.has("car"), favorite::toString);
        assertTrue(favorite.path("links").path("car").asText().endsWith("/api/cars/" + favoritedCarId),
                favorite::toString);
        assertNotNull(favorite.path("createdAt").textValue());
        assertTrue(favorite.path("links").path("self").asText().endsWith(favorites(RIDER) + "/" + favoritedCarId),
                favorite::toString);
        assertTrue(favorite.path("links").path("user").asText().endsWith("/api/users/" + idOf(RIDER)),
                favorite::toString);
    }

    @Test
    void testAUserWithoutFavoritesGetsNoContent() throws Exception {
        // 1.Arrange — the stranger favorited nothing

        // 2.Act
        final MockHttpServletResponse response =
                api.get(favorites(STRANGER), VndMediaType.FAVORITE_LIST_V1_JSON, basic(STRANGER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testAskingForACarAnswersItsFavoriteOnly() throws Exception {
        // 1.Arrange — the rider favorited one of the two cars

        // 2.Act
        final MockHttpServletResponse response = api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON,
                basic(RIDER), request -> request.setQueryString("car=/api/cars/" + favoritedCarId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(1, json(response).size());
    }

    @Test
    void testAskingForACarCarriesTheFirstAndLastPageOfTheAnswer() throws Exception {
        // 1.Arrange — the rider favorited one of the two cars

        // 2.Act
        final MockHttpServletResponse response = api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON,
                basic(RIDER), request -> request.setQueryString("car=/api/cars/" + favoritedCarId));

        // 3.Assert
        final String links = String.join(",", response.getHeaders("Link"));
        assertTrue(links.contains("rel=\"first\""), links);
        assertTrue(links.contains("rel=\"last\""), links);
    }

    @Test
    void testAskingForACarThatIsNotAFavoriteIsNoContent() throws Exception {
        // 1.Arrange — the rider did not favorite the free car

        // 2.Act
        final MockHttpServletResponse response = api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON,
                basic(RIDER), request -> request.setQueryString("car=/api/cars/" + freeCarId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testAnUnparseableCarUriIsABadRequest() throws Exception {
        // 1.Arrange — the filter is not a car URN

        // 2.Act
        final MockHttpServletResponse response = api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON,
                basic(RIDER), request -> request.setQueryString("car=not-a-car"));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testTheFavoritesAreUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {STRANGER, OWNER})
    void testTheFavoritesOfAUserAreForbiddenToAnotherUser(final String viewer) throws Exception {
        // 1.Arrange — the rider's favorites, read by someone else

        // 2.Act
        final MockHttpServletResponse response = api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON, basic(viewer));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @ParameterizedTest
    @CsvSource({
        "'', " + VndMediaType.FAVORITE_LIST_V1_JSON,
        "/{carId}, " + VndMediaType.FAVORITE_V1_JSON
    })
    void testAnAdminReadsTheFavoritesOfAUser(final String path, final String mediaType) throws Exception {
        // 1.Arrange
        final String uri = favorites(RIDER) + path.replace("{carId}", String.valueOf(favoritedCarId));

        // 2.Act
        final MockHttpServletResponse response = api.get(uri, mediaType, basic(ADMIN));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testAFavoriteIsReadByItsCar() throws Exception {
        // 1.Arrange — the favorite of setUp

        // 2.Act
        final MockHttpServletResponse response = api.get(
                favorites(RIDER) + "/" + favoritedCarId, VndMediaType.FAVORITE_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.FAVORITE_V1_JSON, response.getContentType().split(";")[0]);
        final JsonNode favorite = json(response);
        assertTrue(!favorite.has("car"), favorite::toString);
        assertTrue(favorite.path("links").path("car").asText().endsWith("/api/cars/" + favoritedCarId),
                favorite::toString);
    }

    @Test
    void testACarThatIsNotAFavoriteIsNotFound() throws Exception {
        // 1.Arrange — the rider did not favorite the free car

        // 2.Act
        final MockHttpServletResponse response = api.get(
                favorites(RIDER) + "/" + freeCarId, VndMediaType.FAVORITE_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals(VndMediaType.ERROR_V1_JSON, response.getContentType().split(";")[0]);
    }

    @Test
    void testAFavoriteIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response =
                api.get(favorites(RIDER) + "/" + favoritedCarId, VndMediaType.FAVORITE_V1_JSON, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testAFavoriteIsForbiddenToAnotherUser() throws Exception {
        // 1.Arrange — the stranger asks for the rider's favorite

        // 2.Act
        final MockHttpServletResponse response = api.get(
                favorites(RIDER) + "/" + favoritedCarId, VndMediaType.FAVORITE_V1_JSON, basic(STRANGER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAddingAFavoriteAnswersCreatedWithItsLocation() throws Exception {
        // 1.Arrange — the rider did not favorite the free car

        // 2.Act
        final MockHttpServletResponse response = add(RIDER, basic(RIDER), carUri(freeCarId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals(VndMediaType.FAVORITE_V1_JSON, response.getContentType().split(";")[0]);
        assertTrue(response.getHeader("Location").endsWith(favorites(RIDER) + "/" + freeCarId),
                () -> response.getHeader("Location"));
    }

    @Test
    void testAddingAFavoriteStoresIt() throws Exception {
        // 1.Arrange — the rider did not favorite the free car

        // 2.Act
        add(RIDER, basic(RIDER), carUri(freeCarId));

        // 3.Assert
        assertEquals(1, JdbcTestUtils.countRowsInTableWhere(
                jdbcTemplate, "fav_cars", "car_id = " + freeCarId + " AND user_id = " + idOf(RIDER)));
    }

    @Test
    void testAddingAFavoriteTwiceIsAConflict() throws Exception {
        // 1.Arrange — the rider already favorited this car

        // 2.Act
        final MockHttpServletResponse response = add(RIDER, basic(RIDER), carUri(favoritedCarId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
    }

    @Test
    void testAddingYourOwnCarIsForbidden() throws Exception {
        // 1.Arrange — the owner points at their own car

        // 2.Act
        final MockHttpServletResponse response = add(OWNER, basic(OWNER), carUri(freeCarId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAddingACarThatDoesNotExistIsNotFound() throws Exception {
        // 1.Arrange — no car has MISSING_ID

        // 2.Act
        final MockHttpServletResponse response = add(RIDER, basic(RIDER), carUri(MISSING_ID));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAddingWithoutACarIsABadRequest() throws Exception {
        // 1.Arrange — a favorite with a blank car

        // 2.Act
        final MockHttpServletResponse response = add(RIDER, basic(RIDER), " ");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testAddingAFavoriteIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = add(RIDER, null, carUri(freeCarId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testAddingAFavoriteForAnotherUserIsForbiddenAndStoresNothing() throws Exception {
        // 1.Arrange — the stranger writes into the rider's favorites

        // 2.Act
        final MockHttpServletResponse response = add(RIDER, basic(STRANGER), carUri(freeCarId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "fav_cars"));
    }

    @Test
    void testRemovingAFavoriteAnswersNoContentAndDeletesIt() throws Exception {
        // 1.Arrange — the favorite of setUp

        // 2.Act
        final MockHttpServletResponse response =
                api.delete(favorites(RIDER) + "/" + favoritedCarId, null, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "fav_cars"));
    }

    @Test
    void testRemovingAFavoriteOfAPausedCarAnswersNoContentAndDeletesIt() throws Exception {
        // 1.Arrange — the favorited car is paused
        jdbcTemplate.update("UPDATE cars SET status = 'paused' WHERE id = ?", favoritedCarId);

        // 2.Act
        final MockHttpServletResponse response =
                api.delete(favorites(RIDER) + "/" + favoritedCarId, null, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "fav_cars"));
    }

    @Test
    void testAFavoriteOfADeactivatedCarIsNotFoundByCar() throws Exception {
        // 1.Arrange — the favorited car is deactivated
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated' WHERE id = ?", favoritedCarId);

        // 2.Act
        final MockHttpServletResponse response = api.get(
                favorites(RIDER) + "/" + favoritedCarId, VndMediaType.FAVORITE_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testFilteringFavoritesByADeactivatedCarIsNoContent() throws Exception {
        // 1.Arrange — the favorited car is deactivated
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated' WHERE id = ?", favoritedCarId);

        // 2.Act
        final MockHttpServletResponse response = api.get(favorites(RIDER), VndMediaType.FAVORITE_LIST_V1_JSON,
                basic(RIDER), request -> request.setQueryString("car=/api/cars/" + favoritedCarId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testAFavoriteOfABlockedOwnersCarIsNotFoundByCar() throws Exception {
        // 1.Arrange — the owner of the favorited car is blocked
        jdbcTemplate.update("UPDATE users SET blocked = TRUE, block_reason = 'ADMIN' WHERE email = ?", OWNER);

        // 2.Act
        final MockHttpServletResponse response = api.get(
                favorites(RIDER) + "/" + favoritedCarId, VndMediaType.FAVORITE_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testRemovingAFavoriteThatIsNotThereAnswersNoContentWithoutTheCarToo() throws Exception {
        // 1.Arrange — no car has MISSING_ID

        // 2.Act
        final MockHttpServletResponse response =
                api.delete(favorites(RIDER) + "/" + MISSING_ID, null, basic(RIDER));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testRemovingAFavoriteIsUnauthorizedWithoutASession() throws Exception {
        // 1.Arrange — no session

        // 2.Act
        final MockHttpServletResponse response = api.delete(favorites(RIDER) + "/" + favoritedCarId, null, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {STRANGER, ADMIN})
    void testRemovingAFavoriteOfAnotherUserIsForbiddenAndKeepsIt(final String viewer) throws Exception {
        // 1.Arrange — someone else deletes the rider's favorite

        // 2.Act
        final MockHttpServletResponse response =
                api.delete(favorites(RIDER) + "/" + favoritedCarId, null, basic(viewer));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "fav_cars"));
    }

    @Test
    void testAFavoriteReadsTheSameAsWhenItWasCreated() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse created = add(RIDER, basic(RIDER), carUri(freeCarId));

        // 2.Act
        final MockHttpServletResponse read =
                api.get(favorites(RIDER) + "/" + freeCarId, VndMediaType.FAVORITE_V1_JSON, basic(RIDER));

        // 3.Assert
        assertEquals(json(created), json(read));
    }

    private MockHttpServletResponse add(final String owner, final String authorization, final String car)
            throws Exception {
        return api.post(favorites(owner), VndMediaType.FAVORITE_V1_JSON, "{\"car\":\"" + car + "\"}",
                VndMediaType.FAVORITE_V1_JSON, authorization);
    }

    private String favorites(final String email) {
        return "/users/" + idOf(email) + "/favorites";
    }

    private static String carUri(final long carId) {
        return "/api/cars/" + carId;
    }

    private long insertCar(final String plate) {
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, ?, 'MANUAL', 'GASOLINE')",
                idOf(OWNER), plate);
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private static String basic(final String email) {
        return ApiHttpClient.basic(email, PASSWORD);
    }

    private void insertAccount(final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated,"
                        + " member_since, user_role) VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                email, passwordEncoder.encode(PASSWORD), role);
    }

    private static JsonNode json(final MockHttpServletResponse response) throws Exception {
        return MAPPER.readTree(response.getContentAsByteArray());
    }
}
