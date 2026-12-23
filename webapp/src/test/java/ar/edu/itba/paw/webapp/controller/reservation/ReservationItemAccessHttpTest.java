package ar.edu.itba.paw.webapp.controller.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

/**
 * Who reads and changes reservations: {@code GET} and {@code PATCH /reservations/{id}} answer the rider and the owner,
 * 403 to anyone else and 404 when the reservation does not exist; {@code GET /reservations} lists a user's own. Also
 * the representation the {@code Accept} header asks for, the body type of {@code POST /reservations}, and that the
 * owner marking the car returned finishes the reservation.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class ReservationItemAccessHttpTest {

    private static final String OWNER = "item-owner@example.com";
    private static final String RIDER = "item-rider@example.com";
    private static final String STRANGER = "item-stranger@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String CANCEL_BODY = "{\"status\":\"cancelled_by_rider\"}";
    private static final String CAR_RETURNED_BODY = "{\"carReturned\":true}";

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
    private long reservationId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        insertAccount(OWNER);
        insertAccount(RIDER);
        insertAccount(STRANGER);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, 'ITM001', 'MANUAL', 'GASOLINE')",
                idOf(OWNER));
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " SELECT ?, id, ?, ?, 'pending', ?, ? FROM cars WHERE plate = 'ITM001'",
                idOf(RIDER), now.plusDays(10), now.plusDays(12), now, now);
        reservationId = jdbcTemplate.queryForObject("SELECT id FROM reservations", Long.class);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "reservations", "cars", "users");
    }

    @Test
    void testTheRiderReadsTheirReservation() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testTheOwnerReadsTheReservationOfTheirCar() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testAStrangerCannotCancelTheReservationOfOthers() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.patch(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON, CANCEL_BODY,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(STRANGER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testTheRiderListsTheirReservations() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations", VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD),
                request -> request.setQueryString("rider=/users/" + idOf(RIDER)));

        // 3.Assert
        assertEquals("1", response.getHeader("X-Total-Count"));
    }

    @Test
    void testListingTheReservationsOfAnotherUserIsForbidden() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations", VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON, ApiHttpClient.basic(STRANGER, PASSWORD),
                request -> request.setQueryString("rider=/users/" + idOf(RIDER)));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAMissingReservationIsNotFoundForAUser() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + (reservationId + 1000), VndMediaType.RESERVATION_V1_JSON,
                ApiHttpClient.basic(STRANGER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testAReservationOfOthersIsForbidden() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON,
                ApiHttpClient.basic(STRANGER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAnUnchangedReservationIsNotModified() throws Exception {
        // 1.Arrange — the ETag of a first read
        final String etag = getReservation(null).getHeader("ETag");

        // 2.Act
        final MockHttpServletResponse response = getReservation(etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
    }

    @Test
    void testACancelledReservationIsSentAgain() throws Exception {
        // 1.Arrange — the rider cancels after the first read
        final String etag = getReservation(null).getHeader("ETag");
        api.patch("/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON, CANCEL_BODY,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 2.Act
        final MockHttpServletResponse response = getReservation(etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(response.getContentAsString().contains("cancelled_by_rider"), response.getContentAsString());
    }

    @Test
    void testAWildcardAcceptGetsTheFullRepresentation() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + reservationId, "*/*", ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(VndMediaType.RESERVATION_V1_JSON, response.getContentType());
    }

    @Test
    void testTheSummaryIsServedWhenAskedFor() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.get(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_SUMMARY_V1_JSON,
                ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(VndMediaType.RESERVATION_SUMMARY_V1_JSON, response.getContentType());
    }

    @Test
    void testPatchingAMissingReservationIsNotFound() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.patch(
                "/reservations/" + (reservationId + 1000), VndMediaType.RESERVATION_V1_JSON, CANCEL_BODY,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(STRANGER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
    }

    @Test
    void testMovingAReservationWithoutTheReturnDateNamesThatField() throws Exception {
        // 1.Arrange
        final String body = "{\"startDate\": \"2030-06-01\"}";

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON, body,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("endDate", new ObjectMapper().readTree(response.getContentAsString())
                .path("errors").path(0).path("field").asText());
    }

    @Test
    void testCreatingWithTheReservationTypeIsUnsupported() throws Exception {
        // 1.Arrange / 2.Act
        final MockHttpServletResponse response = api.post(
                "/reservations", VndMediaType.RESERVATION_V1_JSON, "{}",
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, response.getStatus());
    }

    @Test
    void testTheOwnerMarkingTheCarReturnedFinishesTheReservation() throws Exception {
        // 1.Arrange
        acceptReservationThatEnded();

        // 2.Act
        api.patch("/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON, CAR_RETURNED_BODY,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals("finished", jdbcTemplate.queryForObject(
                "SELECT status FROM reservations WHERE id = ?", String.class, reservationId));
    }

    @Test
    void testTheOwnerMarkingTheCarReturnedStoresTheReturn() throws Exception {
        // 1.Arrange
        acceptReservationThatEnded();

        // 2.Act
        api.patch("/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON, CAR_RETURNED_BODY,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(Boolean.TRUE, jdbcTemplate.queryForObject(
                "SELECT car_returned AND car_returned_at IS NOT NULL FROM reservations WHERE id = ?",
                Boolean.class, reservationId));
    }

    @Test
    void testTheRiderCannotMarkTheCarReturned() throws Exception {
        // 1.Arrange
        acceptReservationThatEnded();

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON, CAR_RETURNED_BODY,
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(RIDER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    private MockHttpServletResponse getReservation(final String ifNoneMatch) throws Exception {
        return api.get("/reservations/" + reservationId, VndMediaType.RESERVATION_V1_JSON,
                ApiHttpClient.basic(RIDER, PASSWORD), request -> {
                    if (ifNoneMatch != null) {
                        request.addHeader("If-None-Match", ifNoneMatch);
                    }
                });
    }

    private void acceptReservationThatEnded() {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "UPDATE reservations SET status = 'accepted', start_date = ?, end_date = ? WHERE id = ?",
                now.minusDays(3), now.minusDays(1), reservationId);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private void insertAccount(final String email) {
        jdbcTemplate.update(
                "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since, user_role)"
                        + " VALUES (?, 'Test', 'Account', ?, TRUE, DATE '2024-01-01', 'USER')",
                email, passwordEncoder.encode(PASSWORD));
    }
}
