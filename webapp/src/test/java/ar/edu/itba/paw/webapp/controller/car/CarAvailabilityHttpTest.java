package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.web.context.WebApplicationContext;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.WebContextSmokeConfig;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * The owner's availability calendar through the real filters down to an in-memory database. Periods are
 * layered: a newer period decides its days over an older one, and editing or withdrawing a period never
 * touches the days of a newer one.
 */
@SpringJUnitWebConfig(WebContextSmokeConfig.class)
@TestPropertySource(properties = {
        "spring.profiles.active=test",
        "mail.server.password=smoke-test-not-used",
        "app.security.jwt.secret=smoke-test-jwt-secret-at-least-32-bytes-long",
        "app.security.otp.pepper=smoke-test-otp-pepper-at-least-32-bytes-long"
})
class CarAvailabilityHttpTest {

    private static final String OWNER = "availability-owner@example.com";
    private static final String OTHER_USER = "availability-other@example.com";
    private static final String PASSWORD = "secret-pass-12";
    private static final String PLATE = "AVL001";
    private static final ObjectMapper JSON = new ObjectMapper();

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
    private YearMonth month;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate = new JdbcTemplate(dataSource);
        for (final String email : new String[] {OWNER, OTHER_USER}) {
            jdbcTemplate.update(
                    "INSERT INTO users (email, forename, surname, password_hash, email_validated, member_since,"
                            + " user_role) VALUES (?, 'Test', 'User', ?, TRUE, DATE '2024-01-01', 'USER')",
                    email, passwordEncoder.encode(PASSWORD));
        }
        jdbcTemplate.update("INSERT INTO car_brands (name, validated) VALUES ('Fiat', TRUE)");
        jdbcTemplate.update(
                "INSERT INTO car_models (brand_id, name, validated, type)"
                        + " SELECT id, 'Cronos', TRUE, 'SEDAN' FROM car_brands");
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain, model_id)"
                        + " SELECT ?, ?, 'MANUAL', 'GASOLINE', id FROM car_models",
                idOf(OWNER), PLATE);
        month = YearMonth.now(AppTimezone.WALL_ZONE).plusMonths(2);
        api = new ApiHttpClient(applicationContext, springSecurityFilterChain, rydenLocaleFilter);
    }

    @AfterEach
    void tearDown() {
        api.close();
        JdbcTestUtils.deleteFromTables(
                jdbcTemplate, "reservations_availabilities", "reservations", "stored_files", "car_availability", "cars", "car_models",
                "car_brands", "users");
    }

    @Test
    void testTheListHasOnlyTheCurrentPeriodsEachWithItsUrn() throws Exception {
        // 1.Arrange - the newer period covers the first one entirely
        insertPeriod(5, 10, 0);
        final long periodId = insertPeriod(1, 20, 1);

        // 2.Act
        final JsonNode periods = getJsonAnonymously(
                "/cars/" + carId() + "/availabilities", VndMediaType.AVAILABILITY_LIST_V1_JSON);

        // 3.Assert
        assertEquals(1, periods.size());
        assertTrue(periods.get(0).get("links").get("self").asText().endsWith("/availabilities/" + periodId));
        assertFalse(periods.get(0).has("kind"));
    }

    @Test
    void testTheListTakesARangeOfDays() throws Exception {
        // 1.Arrange
        insertPeriod(1, 5, 0);
        insertPeriod(10, 15, 1);

        // 2.Act
        final MockHttpServletResponse response = list("from=" + month.atDay(6) + "&until=" + month.atDay(10));

        // 3.Assert
        assertEquals("1", response.getHeader("X-Total-Count"));
        assertEquals(month.atDay(10).toString(),
                JSON.readTree(response.getContentAsString()).get(0).get("startDate").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {"from=2030-13-45", "until=tomorrow", "from=2030-02-10&until=2030-02-01"})
    void testTheListRejectsAnInvalidRange(final String query) throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = list(query);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testTheOwnerGetsTheStreetNumberWithThePrivateType() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, month.lengthOfMonth(), 0);

        // 2.Act
        final MockHttpServletResponse response = api.get(
                "/cars/" + carId() + "/availabilities/" + periodId,
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("1234", JSON.readTree(response.getContentAsString()).get("startPointNumber").asText());
    }

    @Test
    void testThePublicTypeHasNoStreetNumberEvenForTheOwner() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, month.lengthOfMonth(), 0);

        // 2.Act
        final JsonNode period = getJson("/cars/" + carId() + "/availabilities/" + periodId, request -> { });

        // 3.Assert — one URN and one type give one representation, whoever asks
        assertEquals("Av. Corrientes", period.get("startPointStreet").asText());
        assertFalse(period.has("startPointNumber"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {
            "*/*",
            "application/*",
            VndMediaType.AVAILABILITY_V1_JSON + ", " + VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
            VndMediaType.AVAILABILITY_V1_JSON + ", " + VndMediaType.AVAILABILITY_PRIVATE_V1_JSON + ";q=0.9"
    })
    void testWithoutAPreferenceForThePrivateTypeThePublicOneIsServed(final String accept) throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response =
                api.get(availabilityPath(periodId), accept, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.AVAILABILITY_V1_JSON, response.getContentType());
        assertFalse(JSON.readTree(response.getContentAsString()).has("startPointNumber"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            VndMediaType.AVAILABILITY_PRIVATE_V1_JSON + ", " + VndMediaType.AVAILABILITY_V1_JSON + ";q=0.5",
            VndMediaType.AVAILABILITY_PRIVATE_V1_JSON + ", */*;q=0.1"
    })
    void testThePrivateTypeIsServedWhenItIsPreferred(final String accept) throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response =
                api.get(availabilityPath(periodId), accept, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, response.getContentType());
        assertEquals("1234", JSON.readTree(response.getContentAsString()).get("startPointNumber").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/pdf", "application/json", VndMediaType.CAR_V1_JSON})
    void testAClientThatAcceptsNeitherTypeOfAPeriodIsNotAcceptable(final String accept) throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = api.get(availabilityPath(periodId), accept, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_ACCEPTABLE, response.getStatus());
    }

    @Test
    void testAnAnonymousVisitorCannotAskForThePrivateType() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, month.lengthOfMonth(), 0);

        // 2.Act
        final MockHttpServletResponse response = api.get(
                "/cars/" + carId() + "/availabilities/" + periodId,
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testAnAnonymousVisitorDoesNotSeeTheStreetNumberOfAPeriod() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, month.lengthOfMonth(), 0);

        // 2.Act
        final JsonNode period = getJsonAnonymously(
                "/cars/" + carId() + "/availabilities/" + periodId, VndMediaType.AVAILABILITY_V1_JSON);

        // 3.Assert
        assertFalse(period.has("startPointNumber"));
    }

    @Test
    void testAnAnonymousVisitorDoesNotSeeTheStreetNumberInTheList() throws Exception {
        // 1.Arrange
        insertPeriod(1, month.lengthOfMonth(), 0);

        // 2.Act
        final JsonNode period = getJsonAnonymously(
                "/cars/" + carId() + "/availabilities", VndMediaType.AVAILABILITY_LIST_V1_JSON).get(0);

        // 3.Assert
        assertFalse(period.has("startPointNumber"));
    }

    @Test
    void testEditingOnlyThePriceKeepsThePeriodUrn() throws Exception {
        // 1.Arrange — no reservation was priced with the period
        final long periodId = insertPeriod(1, month.lengthOfMonth(), 0, neighborhoodId());

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/cars/" + carId() + "/availabilities/" + periodId,
                VndMediaType.AVAILABILITY_V1_JSON,
                "{\"dayPrice\": 150}",
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(JSON.readTree(response.getContentAsString()).get("links").get("self").asText()
                .endsWith("/availabilities/" + periodId));
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_availability"));
        assertEquals(0, new BigDecimal("150").compareTo(jdbcTemplate.queryForObject(
                "SELECT day_price FROM car_availability WHERE id = ?", BigDecimal.class, periodId)));
    }

    @Test
    void testEditingTheDatesKeepsThePeriodUrn() throws Exception {
        // 1.Arrange - an older period is under the days the edit drops
        insertPeriod(15, 25, 0);
        final long periodId = insertPeriod(1, 20, 1, neighborhoodId());

        // 2.Act
        final MockHttpServletResponse response = patch(availabilityPath(periodId),
                "{\"dayPrice\": 150, \"endDate\": \"" + month.atDay(17) + "\"}");

        // 3.Assert - same row in the database, and days 18 to 20 are not offered by the older one
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertTrue(response.getHeader("Content-Location").endsWith("/availabilities/" + periodId));
        assertEquals("150.00 " + month.atDay(17), termsOf(periodId));
        assertEquals(List.of("1-17", "21-25"), days(segments("", null)));
    }

    @Test
    void testEditingAPeriodAReservationUsesDoesNotChangeItsRow() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0, neighborhoodId());
        final String reservation = reserve(periodId, 10, 12, "accepted");
        final String termsBefore = termsOf(periodId);
        final JsonNode reservationBefore = getReservation(reservation);

        // 2.Act
        final MockHttpServletResponse response = patch(availabilityPath(periodId),
                "{\"dayPrice\": 150, \"startPointStreet\": \"Av. Santa Fe\"}");

        // 3.Assert - the new terms are in another period, and the reservation reads the same
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final String resultUri = response.getHeader("Content-Location");
        assertFalse(resultUri.endsWith("/availabilities/" + periodId));
        assertEquals(resultUri,
                JSON.readTree(response.getContentAsString()).get("links").get("self").asText());
        assertEquals(termsBefore, termsOf(periodId));
        final MockHttpServletResponse asRider = api.get(
                pathOf(reservationBefore.get("links").get("availability").asText()),
                VndMediaType.AVAILABILITY_V1_JSON, ApiHttpClient.basic(OTHER_USER, PASSWORD));
        assertEquals("Av. Corrientes", JSON.readTree(asRider.getContentAsString()).get("startPointStreet").asText());
        assertEquals(reservationBefore, getReservation(reservation));
    }

    @Test
    void testMovingAReservationTakesTheHandoverTimesTheOwnerOffersNow() throws Exception {
        // 1.Arrange - reserved from 10:00 to 18:00, and then the owner changed the hours of those days
        final String reservation = reserve(insertPeriod(1, 20, 0), 10, 12, "pending");
        final long newPeriodId = insertPeriod(1, 20, 1);
        jdbcTemplate.update("UPDATE car_availability SET check_in_time = TIME '11:00:00',"
                + " check_out_time = TIME '17:00:00' WHERE id = ?", newPeriodId);

        // 2.Act
        final MockHttpServletResponse response = moveReservation(
                reservation, month.atDay(11).toString(), month.atDay(13).toString());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final JsonNode moved = JSON.readTree(response.getContentAsString());
        assertEquals(atWallTime(11, 11), OffsetDateTime.parse(moved.get("startDate").asText()).toInstant());
        assertEquals(atWallTime(13, 17), OffsetDateTime.parse(moved.get("endDate").asText()).toInstant());
        assertEquals(availabilityPath(newPeriodId), pathOf(moved.get("links").get("availability").asText()));
    }

    @Test
    void testMovingAReservationToAnotherHourIsRejected() throws Exception {
        // 1.Arrange - the car is handed over at 10:00
        final String reservation = reserve(insertPeriod(1, 20, 0), 10, 12, "pending");

        // 2.Act
        final MockHttpServletResponse response = moveReservation(
                reservation, month.atDay(11) + "T09:00:00", month.atDay(13) + "T20:00:00");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("reservation.rider.handoverTimeMismatch",
                JSON.readTree(response.getContentAsString()).get("code").asText());
    }

    @Test
    void testARejectedEditSaysWhyInTheRequestLanguage() throws Exception {
        // 1.Arrange — a neighborhood that does not exist
        final long periodId = insertPeriod(1, month.lengthOfMonth(), 0, neighborhoodId());

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                "/cars/" + carId() + "/availabilities/" + periodId,
                VndMediaType.AVAILABILITY_V1_JSON,
                "{\"neighborhoodUri\": \"/neighborhoods/999999\"}",
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD),
                request -> request.addHeader("Accept-Language", "es"));

        // 3.Assert — the field and a text the SPA can show (it used to be null)
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        final JsonNode error = JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8)).get("errors").get(0);
        assertEquals("neighborhoodUri", error.get("field").asText());
        assertEquals("Elegí un barrio de la lista", error.get("message").asText());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"startPointStreet\": \" \"}",
            "{\"dayPrice\": -5}",
            "{\"startPointNumber\": \"12b\"}",
            "{\"checkInTime\": \"15:00\", \"checkOutTime\": \"12:00\"}",
            "{\"endDate\": \"2020-01-01\"}",
            "{\"checkOutTime\": \"09:00\"}",
            "{\"checkInTime\": \"19:00\"}"
    })
    void testAnEditWithAnInvalidFieldIsRejected(final String body) throws Exception {
        // 1.Arrange - from 10:00 to 20:00; the last three are only wrong next to what the period already has
        final long periodId = insertPeriod(1, 20, 0, neighborhoodId());
        final String termsBefore = termsOf(periodId);

        // 2.Act
        final MockHttpServletResponse response = patch(availabilityPath(periodId), body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals(termsBefore, termsOf(periodId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/cars/", "/users/", "/", ""})
    void testAnEditWithAUrnThatIsNotANeighborhoodIsRejected(final String collection) throws Exception {
        // 1.Arrange — the id is the one of a neighborhood that exists
        final long periodId = insertPeriod(1, 20, 0, neighborhoodId());

        // 2.Act
        final MockHttpServletResponse response = patch(
                availabilityPath(periodId), "{\"neighborhoodUri\": \"" + collection + neighborhoodId() + "\"}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("neighborhoodUri", invalidField(response));
    }

    @Test
    void testAddingAPeriodWithAUrnThatIsNotANeighborhoodIsRejected() throws Exception {
        // 1.Arrange
        givenOwnerCanPublish(1);

        // 2.Act
        final MockHttpServletResponse response = postPeriod(1, 3, "/cars/" + neighborhoodId());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("neighborhoodUri", invalidField(response));
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_availability"));
    }

    @Test
    void testWithdrawingAPeriodLeavesTheDaysOfANewerOne() throws Exception {
        // 1.Arrange - the month, and a newer period on days 10-15
        final long periodId = insertPeriod(1, month.lengthOfMonth(), 0);
        insertPeriod(10, 15, 1);

        // 2.Act
        final MockHttpServletResponse response = delete(availabilityPath(periodId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
        assertEquals(List.of("10-15"), days(segments("", null)));
    }

    @Test
    void testAWithdrawnPeriodIsGoneAndAnOlderOneDoesNotComeBack() throws Exception {
        // 1.Arrange - an older period offers days 5 to 25
        insertPeriod(5, 25, 0);
        final long periodId = insertPeriod(1, 20, 1);
        final String path = availabilityPath(periodId);

        // 2.Act
        final MockHttpServletResponse deleted = delete(path);

        // 3.Assert - the row is deleted, and its days are not offered again
        assertEquals(HttpServletResponse.SC_NO_CONTENT, deleted.getStatus());
        assertEquals(0, JdbcTestUtils.countRowsInTableWhere(jdbcTemplate, "car_availability", "id = " + periodId));
        assertEquals(List.of("21-25"), days(segments("", null)));
        assertEquals(HttpServletResponse.SC_NOT_FOUND,
                api.get(path, VndMediaType.AVAILABILITY_V1_JSON, null).getStatus());
        assertEquals(HttpServletResponse.SC_NOT_FOUND, delete(path).getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"finished", "cancelled_by_rider"})
    void testAReservationKeepsItsPeriodAfterItIsWithdrawn(final String status) throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0, neighborhoodId());
        final String reservation = reserve(periodId, 10, 12, status);
        final JsonNode before = getReservation(reservation);

        // 2.Act
        final MockHttpServletResponse deleted = delete(availabilityPath(periodId));

        // 3.Assert - the reservation still links the period it was priced with, which nobody can edit any more
        assertEquals(HttpServletResponse.SC_NO_CONTENT, deleted.getStatus());
        assertEquals(availabilityPath(periodId), pathOf(before.get("links").get("availability").asText()));
        assertEquals(before, getReservation(reservation));
        assertEquals(HttpServletResponse.SC_NOT_FOUND, delete(availabilityPath(periodId)).getStatus());
    }

    @Test
    void testWithdrawingAPeriodWithAnActiveReservationIsAConflict() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0);
        reserve(periodId, 10, 12, "accepted");

        // 2.Act
        final MockHttpServletResponse response = delete(availabilityPath(periodId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
    }

    @Test
    void testAWithdrawalIsOnlyReadableWithThePrivateType() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);
        final String path = pathOf(postWithdrawal(month.atDay(5).toString(), month.atDay(8).toString())
                .getHeader("Location"));

        // 2.Act
        final MockHttpServletResponse asPublic =
                api.get(path, VndMediaType.AVAILABILITY_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert - the public type has the same rows as the list, for the owner too
        assertEquals(HttpServletResponse.SC_NOT_FOUND, asPublic.getStatus());
        assertEquals("carAvailability.notFound",
                JSON.readTree(asPublic.getContentAsString()).get("code").asText());
    }

    @Test
    void testACoveredPeriodIsNotFoundWithEitherType() throws Exception {
        // 1.Arrange
        final String path = availabilityPath(insertPeriod(5, 10, 0));
        insertPeriod(1, 20, 1);

        // 2.Act
        final MockHttpServletResponse asPublic = api.get(path, VndMediaType.AVAILABILITY_V1_JSON, null);
        final MockHttpServletResponse asPrivate = getPrivate(path);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, asPublic.getStatus());
        assertEquals(HttpServletResponse.SC_NOT_FOUND, asPrivate.getStatus());
    }

    @Test
    void testTheOwnerReadsACoveredPeriodAReservationUses() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(5, 10, 0);
        reserve(periodId, 5, 6, "finished");
        insertPeriod(1, 20, 1);

        // 2.Act
        final MockHttpServletResponse response = getPrivate(availabilityPath(periodId));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void testTheRiderReadsThePeriodOfTheirReservationOnceItIsCovered() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(5, 10, 0);
        reserve(periodId, 5, 6, "pending");
        insertPeriod(1, 20, 1);

        // 2.Act
        final MockHttpServletResponse response = api.get(availabilityPath(periodId),
                VndMediaType.AVAILABILITY_V1_JSON, ApiHttpClient.basic(OTHER_USER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final JsonNode period = JSON.readTree(response.getContentAsString());
        assertEquals("Av. Corrientes", period.get("startPointStreet").asText());
        assertFalse(period.has("startPointNumber"));
    }

    @Test
    void testTheRiderGetsTheStreetNumberOnceTheirReceiptIsIn() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0);
        reserve(periodId, 5, 6, "accepted");
        uploadPaymentReceipt();

        // 2.Act
        final MockHttpServletResponse response = getPrivateAsRider(periodId);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("1234", JSON.readTree(response.getContentAsString()).get("startPointNumber").asText());
    }

    @Test
    void testTheRiderIsForbiddenTheStreetNumberWithoutAReceipt() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0);
        reserve(periodId, 5, 6, "pending");

        // 2.Act
        final MockHttpServletResponse response = getPrivateAsRider(periodId);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testTheRiderIsForbiddenTheStreetNumberOfAPeriodTheyDidNotReserve() throws Exception {
        // 1.Arrange
        reserve(insertPeriod(1, 10, 0), 5, 6, "accepted");
        uploadPaymentReceipt();
        final long otherPeriodId = insertPeriod(11, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = getPrivateAsRider(otherPeriodId);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAnotherUserIsForbiddenThePrivateType() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = api.get(availabilityPath(periodId),
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, ApiHttpClient.basic(OTHER_USER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @Test
    void testAPeriodOfAnotherCarIsNotFound() throws Exception {
        // 1.Arrange - a second car of the same owner
        final long periodId = insertPeriod(1, 20, 0);
        jdbcTemplate.update(
                "INSERT INTO cars (owner_id, plate, transmission, powertrain) VALUES (?, ?, 'MANUAL', 'GASOLINE')",
                idOf(OWNER), "AVL002");
        final long otherCarId = jdbcTemplate.queryForObject(
                "SELECT id FROM cars WHERE plate = 'AVL002'", Long.class);
        final String path = "/cars/" + otherCarId + "/availabilities/" + periodId;

        // 2.Act
        final MockHttpServletResponse read = api.get(path, VndMediaType.AVAILABILITY_V1_JSON, null);
        final MockHttpServletResponse edited = patch(path, "{\"dayPrice\": 150}");
        final MockHttpServletResponse deleted = delete(path);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, read.getStatus());
        assertEquals(HttpServletResponse.SC_NOT_FOUND, edited.getStatus());
        assertEquals(HttpServletResponse.SC_NOT_FOUND, deleted.getStatus());
    }

    @ParameterizedTest
    @CsvSource({
            "/availabilities, " + VndMediaType.AVAILABILITY_LIST_V1_JSON,
            "/availabilities/1, " + VndMediaType.AVAILABILITY_V1_JSON,
            "/availabilities/1, " + VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
            "/bookable-segments, " + VndMediaType.BOOKABLE_SEGMENT_LIST_V1_JSON
    })
    void testNothingIsReadOfACarThatDoesNotExist(final String subPath, final String accept) throws Exception {
        // 1.Arrange — no car has that id

        // 2.Act
        final MockHttpServletResponse response =
                api.get("/cars/999999" + subPath, accept, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals("car.notFound", JSON.readTree(response.getContentAsString()).get("code").asText());
    }

    @Test
    void testAnyoneGetsTheBookableSegmentsWithoutTheReservedDays() throws Exception {
        // 1.Arrange — days 10 to 12 are reserved
        reserve(insertPeriod(1, 20, 0), 10, 12, "accepted");

        // 2.Act
        final MockHttpServletResponse response = segments("", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(List.of("1-9", "13-20"), days(response));
    }

    @Test
    void testAPausedCarHasNoBookableSegmentsNotEvenForItsOwner() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);
        jdbcTemplate.update("UPDATE cars SET status = 'paused'");

        // 2.Act
        final MockHttpServletResponse response = segments("", ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testACarWithAPendingModelHasNoBookableSegments() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);
        jdbcTemplate.update("UPDATE car_models SET validated = FALSE");

        // 2.Act
        final MockHttpServletResponse response = segments("", ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NO_CONTENT, response.getStatus());
    }

    @Test
    void testTheOwnerGetsEveryOfferedDayOfAPausedCar() throws Exception {
        // 1.Arrange
        reserve(insertPeriod(1, 20, 0), 10, 12, "accepted");
        jdbcTemplate.update("UPDATE cars SET status = 'paused'");

        // 2.Act
        final MockHttpServletResponse response = segments(
                "offered=true&from=" + month.atDay(1) + "&until=" + month.atEndOfMonth(),
                ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(List.of("1-20"), days(response));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "offered=true"})
    void testASegmentThatNamesItsNeighborhoodLinksIt(final String query) throws Exception {
        // 1.Arrange
        final long neighborhoodId = neighborhoodId();
        final String name = jdbcTemplate.queryForObject(
                "SELECT name FROM neighborhoods WHERE id = ?", String.class, neighborhoodId);
        insertPeriod(1, 20, 0, neighborhoodId);

        // 2.Act
        final MockHttpServletResponse response = segments(query, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        final JsonNode segment = JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8)).get(0);
        assertTrue(segment.get("location").asText().endsWith(", " + name), segment::toString);
        assertTrue(
                segment.get("links").get("neighborhood").asText().endsWith("/neighborhoods/" + neighborhoodId),
                segment::toString);
    }

    @Test
    void testTheOfferedSegmentsNeedASession() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = segments("offered=true", null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void testTheOfferedSegmentsAreForbiddenToAnotherUser() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = segments("offered=true", ApiHttpClient.basic(OTHER_USER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"from=2030-13-45", "until=tomorrow", "from=2030-02-10&until=2030-02-01"})
    void testAnInvalidRangeOfSegmentsIsRejected(final String query) throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = segments(query, null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testAddingAPeriodKeepsTheMinimumRentalDaysOfTheCar() throws Exception {
        // 1.Arrange
        givenOwnerCanPublish(3);

        // 2.Act
        final MockHttpServletResponse response = postPeriod(1, 3);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT minimum_rental_days FROM cars WHERE id = ?", Integer.class, carId()));
    }

    @ParameterizedTest
    @CsvSource({
        "UPDATE cars SET model_id = NULL, car.activate.modelRequired",
        "UPDATE car_models SET validated = FALSE, car.create.modelPending"})
    void testAddingAPeriodToACarWithoutAnApprovedModelIsAConflict(final String change, final String code)
            throws Exception {
        // 1.Arrange
        givenOwnerCanPublish(1);
        jdbcTemplate.update(change);

        // 2.Act
        final MockHttpServletResponse response = postPeriod(1, 3);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals(code, JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_availability"));
    }

    @Test
    void testAddingAPeriodShorterThanTheMinimumRentalDaysIsRejected() throws Exception {
        // 1.Arrange
        givenOwnerCanPublish(3);

        // 2.Act
        final MockHttpServletResponse response = postPeriod(1, 2);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("car.minRentalDays.exceedsPeriod",
                JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(0, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_availability"));
    }

    @Test
    void testWithdrawingDaysCreatesARowTheOwnerCanRead() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = postWithdrawal(month.atDay(5).toString(), month.atDay(8).toString());

        // 3.Assert — 201, and its Location is the new row
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        final MockHttpServletResponse row = getPrivate(pathOf(response.getHeader("Location")));
        assertEquals(HttpServletResponse.SC_OK, row.getStatus());
        assertEquals("withdrawn", JSON.readTree(row.getContentAsString()).get("kind").asText());
        assertEquals(month.atDay(5).toString(), JSON.readTree(row.getContentAsString()).get("startDate").asText());
    }

    @Test
    void testWithdrawingAnInvalidDateIsRejected() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = postWithdrawal("2030-13-45", month.atDay(8).toString());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testWithdrawingARangeThatEndsBeforeItStartsIsRejected() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = postWithdrawal(month.atDay(8).toString(), month.atDay(5).toString());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {"9999-12-31", "+999999999-12-31"})
    void testWithdrawingPastTheHorizonIsRejected(final String endDate) throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = postWithdrawal(month.atDay(5).toString(), endDate);

        // 3.Assert - and no row is left behind
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("carAvailability.beyondPublishHorizon",
                JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_availability"));
    }

    @Test
    void testWithdrawingARangeThatEndedBeforeTodayIsRejected() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);
        final String yesterday = LocalDate.now(AppTimezone.WALL_ZONE).minusDays(1).toString();

        // 2.Act
        final MockHttpServletResponse response = postWithdrawal("2020-01-01", yesterday);

        // 3.Assert - and no row is left behind
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("carAvailability.includesPastDates",
                JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_availability"));
    }

    @Test
    void testAWithdrawalMayStartInThePast() throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = postWithdrawal("2020-01-01", month.atDay(5).toString());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CREATED, response.getStatus());
        assertEquals(List.of("6-20"), days(segments("", null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"kind\": \"deleted\", \"startDate\": \"2030-02-01\", \"endDate\": \"2030-02-02\"}",
            "{\"kind\": \"withdrawn\"}"
    })
    void testAWithdrawalWithoutDatesOrWithAnUnknownKindIsRejected(final String body) throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = postAvailability(body);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testWithdrawingDaysNoPeriodOffersIsAConflict() throws Exception {
        // 1.Arrange
        insertPeriod(1, 10, 0);

        // 2.Act
        final MockHttpServletResponse response =
                postWithdrawal(month.atDay(15).toString(), month.atDay(20).toString());

        // 3.Assert — no row is made up for it
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("carAvailability.nothingToWithdraw",
                JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_availability"));
    }

    @Test
    void testWithdrawingReservedDaysIsAConflict() throws Exception {
        // 1.Arrange
        reserve(insertPeriod(1, 20, 0), 10, 12, "accepted");

        // 2.Act
        final MockHttpServletResponse response =
                postWithdrawal(month.atDay(12).toString(), month.atDay(15).toString());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("carAvailability.withdrawConflict",
                JSON.readTree(response.getContentAsString()).get("code").asText());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "POST   | false | {\"kind\": \"withdrawn\", \"startDate\": \"DAY\", \"endDate\": \"DAY\"}",
        "PATCH  | true  | {\"dayPrice\": 1}",
        "DELETE | true  |"
    })
    void testAnotherUserCannotChangeTheAvailabilityOfTheCar(
            final String verb, final boolean ofThePeriod, final String body) throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0, neighborhoodId());
        final List<Map<String, Object>> before = availabilityRows();
        final String path = ofThePeriod ? availabilityPath(periodId) : "/cars/" + carId() + "/availabilities";

        // 2.Act
        final MockHttpServletResponse response = api.send(
                verb, path, body == null ? null : VndMediaType.AVAILABILITY_V1_JSON,
                body == null ? null : body.replace("DAY", month.atDay(5).toString()),
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, ApiHttpClient.basic(OTHER_USER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        assertEquals(before, availabilityRows());
    }

    private List<Map<String, Object>> availabilityRows() {
        return jdbcTemplate.queryForList("SELECT * FROM car_availability ORDER BY id");
    }

    /** The price and last day the database has for the period. */
    private String termsOf(final long periodId) {
        return jdbcTemplate.queryForObject(
                "SELECT day_price, end_date FROM car_availability WHERE id = ?",
                (rs, rowNum) -> rs.getBigDecimal("day_price").setScale(2) + " " + rs.getDate("end_date"), periodId);
    }

    private String availabilityPath(final long periodId) {
        return "/cars/" + carId() + "/availabilities/" + periodId;
    }

    private MockHttpServletResponse patch(final String path, final String body) throws Exception {
        return api.patch(path, VndMediaType.AVAILABILITY_V1_JSON, body,
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private MockHttpServletResponse delete(final String path) throws Exception {
        return api.delete(path, VndMediaType.AVAILABILITY_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private MockHttpServletResponse postWithdrawal(final String startDate, final String endDate) throws Exception {
        return postAvailability("{\"kind\": \"withdrawn\", \"startDate\": \"" + startDate
                + "\", \"endDate\": \"" + endDate + "\"}");
    }

    private MockHttpServletResponse postAvailability(final String body) throws Exception {
        return api.post("/cars/" + carId() + "/availabilities", VndMediaType.AVAILABILITY_V1_JSON, body,
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private MockHttpServletResponse getPrivate(final String path) throws Exception {
        return api.get(path, VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private void givenOwnerCanPublish(final int minimumRentalDays) {
        jdbcTemplate.update("UPDATE users SET cbu = '2850590940090418135201' WHERE email = ?", OWNER);
        jdbcTemplate.update("UPDATE cars SET minimum_rental_days = ? WHERE id = ?", minimumRentalDays, carId());
    }

    private MockHttpServletResponse postPeriod(final int fromDay, final int toDay) throws Exception {
        return postPeriod(fromDay, toDay, "/neighborhoods/" + neighborhoodId());
    }

    private MockHttpServletResponse postPeriod(final int fromDay, final int toDay, final String neighborhoodUri)
            throws Exception {
        return postAvailability("{\"startDate\": \"" + month.atDay(fromDay) + "\", \"endDate\": \"" + month.atDay(toDay)
                + "\", \"dayPrice\": 100, \"startPointStreet\": \"Av. Corrientes\", \"neighborhoodUri\": \""
                + neighborhoodUri + "\", \"checkInTime\": \"10:00\", \"checkOutTime\": \"20:00\"}");
    }

    private static String invalidField(final MockHttpServletResponse response) throws Exception {
        return JSON.readTree(response.getContentAsString()).path("errors").path(0).path("field").asText();
    }

    /** The path the test client takes, out of an absolute URN. */
    private static String pathOf(final String uri) {
        return uri.substring(uri.indexOf("/cars/"));
    }

    private MockHttpServletResponse segments(final String query, final String authorization) throws Exception {
        return api.get("/cars/" + carId() + "/bookable-segments", VndMediaType.BOOKABLE_SEGMENT_LIST_V1_JSON,
                authorization, request -> request.setQueryString(query));
    }

    /** The segments of the answer as {@code firstDay-lastDay} of the month. */
    private static List<String> days(final MockHttpServletResponse response) throws Exception {
        final List<String> days = new ArrayList<>();
        for (final JsonNode segment : JSON.readTree(response.getContentAsString())) {
            days.add(LocalDate.parse(segment.get("from").asText()).getDayOfMonth()
                    + "-" + LocalDate.parse(segment.get("to").asText()).getDayOfMonth());
        }
        return days;
    }

    private JsonNode getReservation(final String path) throws Exception {
        final MockHttpServletResponse response =
                api.get(path, VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(OTHER_USER, PASSWORD));
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        return JSON.readTree(response.getContentAsString());
    }

    /** A reservation of days {@code fromDay} to {@code toDay} priced with {@code periodId}; returns its path. */
    private String reserve(final long periodId, final int fromDay, final int toDay, final String status) {
        jdbcTemplate.update(
                "INSERT INTO reservations (rider_id, car_id, start_date, end_date, status, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, NOW(), NOW())",
                idOf(OTHER_USER), carId(),
                Timestamp.from(month.atDay(fromDay).atTime(10, 0).atZone(AppTimezone.WALL_ZONE).toInstant()),
                Timestamp.from(month.atDay(toDay).atTime(18, 0).atZone(AppTimezone.WALL_ZONE).toInstant()),
                status);
        jdbcTemplate.update(
                "INSERT INTO reservations_availabilities (reservation_id, availability_id)"
                        + " SELECT MAX(id), ? FROM reservations", periodId);
        return "/reservations/" + jdbcTemplate.queryForObject("SELECT MAX(id) FROM reservations", Long.class);
    }

    private MockHttpServletResponse moveReservation(final String path, final String startDate, final String endDate)
            throws Exception {
        return api.patch(path, VndMediaType.RESERVATION_V1_JSON,
                "{\"startDate\": \"" + startDate + "\", \"endDate\": \"" + endDate + "\"}",
                VndMediaType.RESERVATION_V1_JSON, ApiHttpClient.basic(OTHER_USER, PASSWORD));
    }

    private Instant atWallTime(final int day, final int hour) {
        return month.atDay(day).atTime(hour, 0).atZone(AppTimezone.WALL_ZONE).toInstant();
    }

    /** Gives the only reservation its payment receipt. */
    private void uploadPaymentReceipt() {
        jdbcTemplate.update(
                "INSERT INTO stored_files (uploader_user_id, file_name, content_type, byte_array, size_bytes, created_at)"
                        + " VALUES (?, 'receipt.pdf', 'application/pdf', X'01', 1, NOW())", idOf(OTHER_USER));
        jdbcTemplate.update("UPDATE reservations SET payment_receipt_file_id = (SELECT MAX(id) FROM stored_files)");
    }

    private MockHttpServletResponse getPrivateAsRider(final long periodId) throws Exception {
        return api.get(availabilityPath(periodId), VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OTHER_USER, PASSWORD));
    }

    private MockHttpServletResponse list(final String query) throws Exception {
        return api.get("/cars/" + carId() + "/availabilities", VndMediaType.AVAILABILITY_LIST_V1_JSON,
                null, request -> request.setQueryString(query));
    }

    private JsonNode getJson(
            final String path,
            final Consumer<MockHttpServletRequest> customize)
            throws Exception {
        final MockHttpServletResponse response = api.get(
                path, VndMediaType.AVAILABILITY_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD), customize);
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        return JSON.readTree(response.getContentAsString());
    }

    private JsonNode getJsonAnonymously(final String path, final String accept) throws Exception {
        final MockHttpServletResponse response = api.get(path, accept, null);
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        return JSON.readTree(response.getContentAsString());
    }

    /** A period of {@code month} without neighborhood, created {@code minutesLater} minutes after the first one. */
    private long insertPeriod(final int fromDay, final int toDay, final int minutesLater) {
        return insertPeriod(fromDay, toDay, minutesLater, null);
    }

    /** A period of {@code month}, created {@code minutesLater} minutes after the first one (newer wins). */
    private long insertPeriod(final int fromDay, final int toDay, final int minutesLater, final Long neighborhoodId) {
        final LocalDate from = month.atDay(fromDay);
        final LocalDate to = month.atDay(toDay);
        final Timestamp createdAt = Timestamp.from(
                OffsetDateTime.of(2024, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC).plusMinutes(minutesLater).toInstant());
        jdbcTemplate.update(
                // The id comes from the sequence Hibernate uses, as the column default does in PostgreSQL.
                "INSERT INTO car_availability (id, car_id, start_date, end_date, created_at, updated_at, day_price,"
                        + " start_point_street, start_point_number, neighborhood_id, check_in_time, check_out_time, kind)"
                        + " VALUES (NEXT VALUE FOR car_availability_id_seq, ?, ?, ?, ?, ?, 100, 'Av. Corrientes', '1234', ?,"
                        + " TIME '10:00:00',"
                        + " TIME '20:00:00', 'offered')",
                carId(), Date.valueOf(from), Date.valueOf(to), createdAt, createdAt, neighborhoodId);
        return jdbcTemplate.queryForObject(
                "SELECT MAX(id) FROM car_availability WHERE car_id = ?", Long.class, carId());
    }

    private long neighborhoodId() {
        return jdbcTemplate.queryForObject("SELECT MIN(id) FROM neighborhoods", Long.class);
    }

    private long carId() {
        return jdbcTemplate.queryForObject("SELECT id FROM cars WHERE plate = ?", Long.class, PLATE);
    }

    private long idOf(final String email) {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }
}
