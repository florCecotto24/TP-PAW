package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Date;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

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

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * Conditional {@code GET /cars/{id}} through the real filters down to an in-memory database where the owner has
 * a car with a cover photo and a second one. The gallery changes by SQL, which leaves {@code updated_at} alone.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarItemCacheHttpTest {

    private static final String OWNER = "cache-owner@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final long COVER = 9201;
    private static final long SECOND = 9202;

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
                        + " VALUES (?, 'Test', 'Owner', ?, TRUE, DATE '2024-01-01', 'USER')",
                OWNER, passwordEncoder.encode(PASSWORD));
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Cache', TRUE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Conditional', TRUE, 'SEDAN' FROM car_brands WHERE name = 'Cache'");
        insertCar("CCH001");
        insertPhoto(COVER, 1);
        insertPhoto(SECOND, 2);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "car_pictures", "images", "car_availability", "cars", "car_models", "car_brands", "users");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        VndMediaType.CAR_V1_JSON, VndMediaType.CAR_PRIVATE_V1_JSON, VndMediaType.CAR_SUMMARY_V1_JSON})
    void testACarWithAnotherCoverIsSentAgainWithItsNewLink(final String representation) throws Exception {
        // 1.Arrange — the second photo becomes the cover after the first read
        final String etag = getCar(representation, null).getHeader("ETag");
        jdbcTemplate.update("DELETE FROM car_pictures WHERE id = ?", COVER);

        // 2.Act
        final MockHttpServletResponse response = getCar(representation, etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(response.getContentAsString().contains("/pictures/" + SECOND), response.getContentAsString());
    }

    @Test
    void testACarThatLosesItsLastPhotoIsSentAgain() throws Exception {
        // 1.Arrange — no photo is left after the first read
        final String etag = getCar(VndMediaType.CAR_V1_JSON, null).getHeader("ETag");
        jdbcTemplate.update("DELETE FROM car_pictures");

        // 2.Act
        final MockHttpServletResponse response = getCar(VndMediaType.CAR_V1_JSON, etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testTheSummaryIsSentAgainWhenThePriceChanges() throws Exception {
        // 1.Arrange — the car has no price at the first read, and offering days leaves its row alone
        final String etag = getCar(VndMediaType.CAR_SUMMARY_V1_JSON, null).getHeader("ETag");
        offer("CCH001", 100);

        // 2.Act
        final MockHttpServletResponse response = getCar(VndMediaType.CAR_SUMMARY_V1_JSON, etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testTheSummaryIsSentAgainWhenOtherCarsMoveItsPlaceInTheMarket() throws Exception {
        // 1.Arrange — nothing to compare the car with at the first read, two cars of its model at the second
        offer("CCH001", 100);
        final String etag = getCar(VndMediaType.CAR_SUMMARY_V1_JSON, null).getHeader("ETag");
        insertCar("CCH002");
        offer("CCH002", 300);
        insertCar("CCH003");
        offer("CCH003", 300);

        // 2.Act
        final MockHttpServletResponse response = getCar(VndMediaType.CAR_SUMMARY_V1_JSON, etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        VndMediaType.CAR_V1_JSON, VndMediaType.CAR_PRIVATE_V1_JSON, VndMediaType.CAR_SUMMARY_V1_JSON})
    void testAnUnchangedCarIsNotModified(final String representation) throws Exception {
        // 1.Arrange — the ETag of a first read
        final String etag = getCar(representation, null).getHeader("ETag");

        // 2.Act
        final MockHttpServletResponse response = getCar(representation, etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
    }

    @Test
    void testAskingForAnotherVersionOfTheCarIsAnErrorOfTheApi() throws Exception {
        // 1.Arrange — no version of the car has this ETag

        // 2.Act
        final MockHttpServletResponse response = api.get(
                "/cars/" + carId(), VndMediaType.CAR_V1_JSON, null, request -> request.addHeader("If-Match", "\"other\""));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_PRECONDITION_FAILED, response.getStatus());
        assertTrue(response.getContentAsString().contains("error.preconditionFailed"), response.getContentAsString());
    }

    @Test
    void testEachRepresentationOfACarHasItsOwnEtag() throws Exception {
        // 1.Arrange
        final Set<String> etags = new HashSet<>();

        // 2.Act
        for (final String representation : new String[] {
            VndMediaType.CAR_V1_JSON, VndMediaType.CAR_PRIVATE_V1_JSON, VndMediaType.CAR_SUMMARY_V1_JSON}) {
            etags.add(getCar(representation, null).getHeader("ETag"));
        }

        // 3.Assert
        assertEquals(3, etags.size());
    }

    private MockHttpServletResponse getCar(final String accept, final String ifNoneMatch) throws Exception {
        return api.get("/cars/" + carId(), accept, ApiHttpClient.basic(OWNER, PASSWORD), request -> {
            if (ifNoneMatch != null) {
                request.addHeader("If-None-Match", ifNoneMatch);
            }
        });
    }

    private long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = 'CCH001'", Long.class);
    }

    private void insertCar(final String plate) {
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, model_id)"
                        + " SELECT u.id, ?, 'MANUAL', 'GASOLINE', m.id FROM users u, car_models m"
                        + " WHERE u.email = ? AND m.name = 'Conditional'",
                plate, OWNER);
    }

    private void offer(final String plate, final int dayPrice) {
        jdbcTemplate.update(
                "INSERT INTO car_availability (car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, check_in_time, check_out_time, kind)"
                        + " SELECT id, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, 'Belgrano', TIME '10:00:00',"
                        + " TIME '18:00:00', 'offered' FROM cars WHERE plate = ?",
                Date.valueOf(LocalDate.now()), Date.valueOf(LocalDate.now().plusMonths(2)), dayPrice, plate);
    }

    private void insertPhoto(final long pictureId, final int displayOrder) {
        jdbcTemplate.update(
                "INSERT INTO images (id, image_name, content_type, byte_array) VALUES (?, 'photo', 'image/png', ?)",
                pictureId, new byte[] {1, 2, 3});
        jdbcTemplate.update(
                "INSERT INTO car_pictures (id, car_id, image_id, display_order, created_at, updated_at)"
                        + " SELECT ?, id, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP FROM cars WHERE plate = 'CCH001'",
                pictureId, pictureId, displayOrder);
    }
}
