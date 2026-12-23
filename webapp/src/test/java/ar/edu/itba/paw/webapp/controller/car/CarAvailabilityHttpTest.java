package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.jdbc.JdbcTestUtils;

import com.fasterxml.jackson.databind.JsonNode;

import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/**
 * The owner's availability calendar through the real filters down to an in-memory database. Periods are
 * layered: a newer period decides its days over an older one, and editing or withdrawing a period never
 * touches the days of a newer one.
 */
class CarAvailabilityHttpTest extends CarAvailabilityHttpTestSupport {

    @ParameterizedTest
    @ValueSource(strings = {VndMediaType.AVAILABILITY_V1_JSON, VndMediaType.AVAILABILITY_PRIVATE_V1_JSON})
    void testAnUnchangedPeriodIsNotModified(final String representation) throws Exception {
        // 1.Arrange — the ETag of a first read
        final long periodId = insertPeriod(1, 10, 0, neighborhoodId());
        final String etag = getPeriod(periodId, representation, null).getHeader("ETag");

        // 2.Act
        final MockHttpServletResponse response = getPeriod(periodId, representation, etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_MODIFIED, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(strings = {VndMediaType.AVAILABILITY_V1_JSON, VndMediaType.AVAILABILITY_PRIVATE_V1_JSON})
    void testAnEditedPeriodIsSentAgain(final String representation) throws Exception {
        // 1.Arrange — the owner changes the price after the first read
        final long periodId = insertPeriod(1, 10, 0, neighborhoodId());
        final String etag = getPeriod(periodId, representation, null).getHeader("ETag");
        patch(availabilityPath(periodId), "{\"dayPrice\": 250}");

        // 2.Act
        final MockHttpServletResponse response = getPeriod(periodId, representation, etag);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(250, JSON.readTree(response.getContentAsString()).get("dayPrice").asInt());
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
        assertEquals("offered", periods.get(0).get("kind").asText());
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
    void testAPeriodOfADeactivatedCarIsNotEdited() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, month.lengthOfMonth(), 0, neighborhoodId());
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated'");

        // 2.Act
        final MockHttpServletResponse response = api.patch(
                availabilityPath(periodId),
                VndMediaType.AVAILABILITY_V1_JSON,
                "{\"dayPrice\": 150}",
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON,
                ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, response.getStatus());
        assertEquals("car.invalidStatusTransition",
                JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(0, new BigDecimal("100").compareTo(jdbcTemplate.queryForObject(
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
    void testEditingAReservedPeriodWithWithdrawnDaysInTheMiddleLinksToTheListWithBothParts() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0, neighborhoodId());
        final long withdrawnId = insertPeriod(8, 9, 1);
        jdbcTemplate.update("UPDATE car_availability SET kind = 'withdrawn' WHERE id = ?", withdrawnId);
        reserve(periodId, 10, 12, "accepted");

        // 2.Act
        final MockHttpServletResponse response = patch(availabilityPath(periodId), "{\"dayPrice\": 150}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final String link = response.getHeader("Link");
        assertTrue(link.endsWith("/cars/" + carId() + "/availabilities>; rel=\"collection\""), link);
        final JsonNode periods = getJsonAnonymously(
                "/cars/" + carId() + "/availabilities", VndMediaType.AVAILABILITY_LIST_V1_JSON);
        assertEquals(2, periods.size(), periods::toString);
        assertEquals(month.atDay(1).toString(), periods.get(0).get("startDate").asText());
        assertEquals(month.atDay(7).toString(), periods.get(0).get("endDate").asText());
        assertEquals(month.atDay(10).toString(), periods.get(1).get("startDate").asText());
        assertEquals(month.atDay(20).toString(), periods.get(1).get("endDate").asText());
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
    void testAnEditWithoutFieldsIsRejectedOnTheBody() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0, neighborhoodId());

        // 2.Act
        final MockHttpServletResponse response = patch(availabilityPath(periodId), "{}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("body", JSON.readTree(response.getContentAsString()).at("/errors/0/field").asText());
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

        // 3.Assert — the field and a text the SPA can show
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

    @ParameterizedTest
    @ValueSource(strings = {"offered=1", "offered=si"})
    void testAnUnreadableOfferedFlagIsABadRequest(final String query) throws Exception {
        // 1.Arrange
        insertPeriod(1, 20, 0);

        // 2.Act
        final MockHttpServletResponse response = segments(query, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
    }

    @Test
    void testAPeriodWithoutItsStartDateSaysSo() throws Exception {
        // 1.Arrange — no startDate

        // 2.Act
        final MockHttpServletResponse response = postAvailability(
                "{\"kind\": \"withdrawn\", \"endDate\": \"" + month.atDay(5) + "\"}");

        // 3.Assert
        assertTrue(response.getContentAsString().contains("la fecha de inicio."), response.getContentAsString());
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
    void testRaisingTheMinimumAboveAPeriodStillOfferedIsRejected() throws Exception {
        // 1.Arrange
        insertPeriod(1, 5, 0);

        // 2.Act
        final MockHttpServletResponse response = patchCar("{\"minimumRentalDays\": 6}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_BAD_REQUEST, response.getStatus());
        assertEquals("car.minRentalDays.exceedsPeriod",
                JSON.readTree(response.getContentAsString()).get("code").asText());
        assertEquals(1, minimumRentalDays());
    }

    @Test
    void testTheMinimumMayBeAsLongAsTheShortestPeriod() throws Exception {
        // 1.Arrange
        insertPeriod(1, 5, 0);

        // 2.Act
        final MockHttpServletResponse response = patchCar("{\"minimumRentalDays\": 5}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(5, minimumRentalDays());
    }

    @Test
    void testAPeriodThatEndedDoesNotLimitTheMinimum() throws Exception {
        // 1.Arrange
        month = month.minusMonths(4);
        insertPeriod(1, 5, 0);

        // 2.Act
        final MockHttpServletResponse response = patchCar("{\"minimumRentalDays\": 10}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals(10, minimumRentalDays());
    }

    @Test
    void testSendingTheSameMinimumAgainWithAShorterPeriodIsAccepted() throws Exception {
        // 1.Arrange
        insertPeriod(1, 2, 0);
        jdbcTemplate.update("UPDATE cars SET minimum_rental_days = 3");

        // 2.Act
        final MockHttpServletResponse response =
                patchCar("{\"description\": \"Updated\", \"minimumRentalDays\": 3}");

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        assertEquals("Updated", jdbcTemplate.queryForObject("SELECT description FROM cars", String.class));
    }

    private MockHttpServletResponse patchCar(final String body) throws Exception {
        return api.patch("/cars/" + carId(), VndMediaType.CAR_V1_JSON, body,
                VndMediaType.CAR_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private int minimumRentalDays() {
        return jdbcTemplate.queryForObject("SELECT minimum_rental_days FROM cars", Integer.class);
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

    private MockHttpServletResponse patch(final String path, final String body) throws Exception {
        return api.patch(path, VndMediaType.AVAILABILITY_V1_JSON, body,
                VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }

    private MockHttpServletResponse getPeriod(
            final long periodId, final String representation, final String ifNoneMatch) throws Exception {
        return api.get(availabilityPath(periodId), representation, ApiHttpClient.basic(OWNER, PASSWORD), request -> {
            if (ifNoneMatch != null) {
                request.addHeader("If-None-Match", ifNoneMatch);
            }
        });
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
}
