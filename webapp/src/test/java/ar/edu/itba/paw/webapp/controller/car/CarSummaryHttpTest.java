package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.StreamSupport;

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
 * {@code car.summary} of the same car, through its item and through every list that has it. The offered car has a
 * price, a cover and two cars of its model to compare it with; the others have a pending model and none at all.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarSummaryHttpTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OWNER = "owner@example.com";
    private static final String FAN = "fan@example.com";
    private static final String ADMIN = "admin@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final long COVER = 9301;
    private static final String OFFERED = "OFF001";
    private static final String PENDING = "PND001";
    private static final String WITHOUT_MODEL = "NOM001";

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
        // Explicit ids: an HSQLDB identity starts at 0, which no PostgreSQL sequence gives, and an owner 0 is unknown
        insertAccount(9301, OWNER, "USER");
        insertAccount(9302, FAN, "USER");
        insertAccount(9303, ADMIN, "ADMIN");
        insertModel("Known", "Common", true);
        insertModel("Proposed", "Waiting", false);
        insertCar(OFFERED, "Common");
        insertCar("OFF002", "Common");
        insertCar("OFF003", "Common");
        insertCar(PENDING, "Waiting");
        insertCar(WITHOUT_MODEL, null);
        offer(OFFERED, 50);
        offer("OFF002", 100);
        offer("OFF003", 100);
        jdbcTemplate.update(
                "INSERT INTO images (id, image_name, content_type, byte_array) VALUES (?, 'photo', 'image/png', ?)",
                COVER, new byte[] {1, 2, 3});
        jdbcTemplate.update(
                "INSERT INTO car_pictures (id, car_id, image_id, display_order, created_at, updated_at)"
                        + " VALUES (?, ?, ?, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                COVER, carId(OFFERED), COVER);
        jdbcTemplate.update(
                "INSERT INTO fav_cars (car_id, user_id, favorited_at) VALUES (?, ?, CURRENT_TIMESTAMP)",
                carId(OFFERED), idOf(FAN));
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reservations", "fav_cars", "car_pictures", "images",
                "car_availability", "cars", "car_models", "car_brands", "users");
    }

    @ParameterizedTest
    @CsvSource({
        "browse," + OFFERED,
        "similar," + OFFERED,
        "favorites," + OFFERED,
        "owner," + OFFERED,
        "owner," + PENDING,
        "owner," + WITHOUT_MODEL,
        "admin," + OFFERED,
        "admin," + PENDING,
        "admin," + WITHOUT_MODEL})
    void testACarIsTheSameInAListAndInItsItem(final String list, final String plate) throws Exception {
        // 1.Arrange
        final JsonNode item = item(plate);

        // 2.Act
        final JsonNode listed = listed(list, plate);

        // 3.Assert
        assertEquals(item, listed);
    }

    @Test
    void testTheItemHasThePriceAndItsPlaceInTheMarket() throws Exception {
        // 1.Arrange — half the price of the other two cars of the model

        // 2.Act
        final JsonNode item = item(OFFERED);

        // 3.Assert
        assertEquals(50, item.get("dayPrice").asInt());
        assertEquals("below_market", item.get("priceMarketPosition").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {OFFERED, PENDING})
    void testACarWithAModelLinksItAndItsBrand(final String plate) throws Exception {
        // 1.Arrange — a car of a validated model and one of a pending model

        // 2.Act
        final JsonNode links = item(plate).get("links");

        // 3.Assert
        final String brandPath = "/brands/" + catalogId(plate, "cm.brand_id");
        assertEquals(brandPath, pathOf(links.get("brand")));
        assertEquals(brandPath + "/models/" + catalogId(plate, "cm.id"), pathOf(links.get("model")));
    }

    @Test
    void testACarWithoutAModelHasNoCatalogLinks() throws Exception {
        // 1.Arrange — a car whose model was rejected

        // 2.Act
        final JsonNode links = item(WITHOUT_MODEL).get("links");

        // 3.Assert
        final Set<String> relations = new HashSet<>();
        links.fieldNames().forEachRemaining(relations::add);
        relations.retainAll(Set.of("model", "brand", "price-insight"));
        assertEquals(Set.of(), relations);
    }

    @Test
    void testTheReservationsLinkLeadsTheOwnerToThoseOfThatCar() throws Exception {
        // 1.Arrange — another car of the same owner has one too
        insertReservation(OFFERED);
        insertReservation("OFF002");
        final String link = item(OFFERED).path("links").path("reservations").asText();

        // 2.Act
        final JsonNode reservations =
                follow(link, VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(List.of("/cars/" + carId(OFFERED)), StreamSupport.stream(reservations.spliterator(), false)
                .map(reservation -> pathOf(reservation.get("links").get("car")))
                .toList());
    }

    @Test
    void testTheCarsLinkOfANeighborhoodLeadsToTheCarsHandedOverThere() throws Exception {
        // 1.Arrange — the other cars have no neighborhood
        final long neighborhoodId = jdbcTemplate.queryForObject("SELECT MIN(id) FROM neighborhoods", Long.class);
        jdbcTemplate.update(
                "UPDATE car_availability SET neighborhood_id = ? WHERE car_id = ?", neighborhoodId, carId(OFFERED));
        final String link = body(api.get("/neighborhoods/" + neighborhoodId, VndMediaType.NEIGHBORHOOD_V1_JSON, null))
                .path("links").path("cars").asText();

        // 2.Act
        final JsonNode cars = follow(link, VndMediaType.CAR_SUMMARY_LIST_V1_JSON, null);

        // 3.Assert
        assertEquals(List.of("/cars/" + carId(OFFERED)), StreamSupport.stream(cars.spliterator(), false)
                .map(car -> pathOf(car.get("links").get("self")))
                .toList());
    }

    private JsonNode follow(final String link, final String accept, final String authorization) throws Exception {
        final URI uri = URI.create(link);
        final MockHttpServletResponse response = api.get(uri.getPath().replaceFirst("^.*/api", ""), accept,
                authorization, request -> request.setQueryString(uri.getRawQuery()));
        assertEquals(HttpServletResponse.SC_OK, response.getStatus(), response.getContentAsString());
        return body(response);
    }

    private void insertReservation(final String plate) {
        jdbcTemplate.update(
                "INSERT INTO reservations (car_id, rider_id, start_date, end_date, status, total_price,"
                        + " created_at, updated_at, car_returned)"
                        + " VALUES (?, ?, ?, ?, 'accepted', 100, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, FALSE)",
                carId(plate), idOf(FAN), Date.valueOf(LocalDate.now().plusDays(5)),
                Date.valueOf(LocalDate.now().plusDays(8)));
    }

    private JsonNode item(final String plate) throws Exception {
        return body(api.get("/cars/" + carId(plate), VndMediaType.CAR_SUMMARY_V1_JSON, null));
    }

    private JsonNode listed(final String list, final String plate) throws Exception {
        final String query = switch (list) {
            case "similar" -> "similarTo=" + urn("/cars/" + carId("OFF002"));
            case "favorites" -> "favoriteOf=" + urn("/users/" + idOf(FAN));
            case "owner" -> "owner=" + urn("/users/" + idOf(OWNER));
            case "admin" -> "status=all";
            default -> "sort=price_asc";
        };
        final String email = switch (list) {
            case "favorites" -> FAN;
            case "admin" -> ADMIN;
            default -> null;
        };
        final JsonNode cars = body(api.get(
                "/cars",
                VndMediaType.CAR_SUMMARY_LIST_V1_JSON,
                email == null ? null : ApiHttpClient.basic(email, PASSWORD),
                request -> request.setQueryString(query)));
        final String path = "/cars/" + carId(plate);
        return StreamSupport.stream(cars.spliterator(), false)
                .filter(car -> path.equals(pathOf(car.get("links").get("self"))))
                .findFirst().orElseThrow();
    }

    private static JsonNode body(final MockHttpServletResponse response) throws Exception {
        return JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8));
    }

    private static String pathOf(final JsonNode link) {
        return link.asText().replaceFirst("^.*/api", "");
    }

    private static String urn(final String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private long catalogId(final String plate, final String column) {
        return jdbcTemplate.queryForObject(
                "SELECT " + column + " FROM cars c JOIN car_models cm ON cm.id = c.model_id WHERE c.plate = ?",
                Long.class, plate);
    }

    private long carId(final String plate) {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, plate);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private void insertModel(final String brand, final String model, final boolean validated) {
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES (?, ?)", brand, validated);
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, ?, ?, 'SEDAN' FROM car_brands WHERE name = ?",
                model, validated, brand);
    }

    private void insertCar(final String plate, final String model) {
        final Long modelId = model == null
                ? null
                : jdbcTemplate.queryForObject("SELECT id FROM car_models WHERE name = ?", Long.class, model);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, model_id, minimum_rental_days)"
                        + " VALUES (?, ?, 'MANUAL', 'GASOLINE', ?, 3)",
                idOf(OWNER), plate, modelId);
    }

    private void offer(final String plate, final int dayPrice) {
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, check_in_time, check_out_time, kind)"
                        + " VALUES (?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, 'Belgrano', TIME '10:00:00',"
                        + " TIME '18:00:00', 'offered')",
                carId(plate), Date.valueOf(LocalDate.now()), Date.valueOf(LocalDate.now().plusMonths(2)), dayPrice);
    }

    private void insertAccount(final long id, final String email, final String role) {
        jdbcTemplate.update(
                "INSERT INTO users (id, email, forename, surname, password_hash, email_validated, member_since,"
                        + " user_role) VALUES (?, ?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', ?)",
                id, email, passwordEncoder.encode(PASSWORD), role);
    }
}
