package ar.edu.itba.paw.webapp.controller.car;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.time.LocalDate;
import java.util.List;

import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.jdbc.JdbcTestUtils;

import com.fasterxml.jackson.databind.JsonNode;

import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.controller.ApiHttpClient;

/** Withdrawing days of a car through the API, and what stays readable of a withdrawn or covered period. */
class CarAvailabilityWithdrawalHttpTest extends CarAvailabilityHttpTestSupport {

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
    void testThePeriodsOfADeactivatedCarAreNotWithdrawn() throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(1, 20, 0);
        jdbcTemplate.update("UPDATE cars SET status = 'deactivated'");

        // 2.Act
        final MockHttpServletResponse aPeriod = delete(availabilityPath(periodId));
        final MockHttpServletResponse someDays =
                postWithdrawal(month.atDay(5).toString(), month.atDay(8).toString());

        // 3.Assert
        assertEquals(HttpServletResponse.SC_CONFLICT, aPeriod.getStatus());
        assertEquals(HttpServletResponse.SC_CONFLICT, someDays.getStatus());
        assertEquals(1, JdbcTestUtils.countRowsInTable(jdbcTemplate, "car_availability"));
    }

    @Test
    void testTheOwnerFollowsTheLocationOfAWithdrawalWithoutAskingForAType() throws Exception {
        // 1.Arrange
        final String path = withdrawnPath();

        // 2.Act
        final MockHttpServletResponse response = api.get(path, null, ApiHttpClient.basic(OWNER, PASSWORD));

        // 3.Assert - the public representation, without the street number
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
        final JsonNode row = JSON.readTree(response.getContentAsString());
        assertEquals("withdrawn", row.get("kind").asText());
        assertFalse(row.has("startPointNumber"));
    }

    @Test
    void testAnAdminReadsAWithdrawalWithThePublicType() throws Exception {
        // 1.Arrange
        final String path = withdrawnPath();
        jdbcTemplate.update("UPDATE users SET user_role = 'ADMIN' WHERE email = ?", OTHER_USER);

        // 2.Act
        final MockHttpServletResponse response =
                api.get(path, VndMediaType.AVAILABILITY_V1_JSON, ApiHttpClient.basic(OTHER_USER, PASSWORD));

        // 3.Assert
        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testAWithdrawalIsNotFoundForWhoeverOnlySeesTheCar(final boolean signedIn) throws Exception {
        // 1.Arrange
        final String path = withdrawnPath();

        // 2.Act
        final MockHttpServletResponse response = api.get(path, VndMediaType.AVAILABILITY_V1_JSON,
                signedIn ? ApiHttpClient.basic(OTHER_USER, PASSWORD) : null);

        // 3.Assert
        assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        assertEquals("carAvailability.notFound",
                JSON.readTree(response.getContentAsString()).get("code").asText());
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

    @ParameterizedTest
    @ValueSource(strings = {VndMediaType.AVAILABILITY_V1_JSON, VndMediaType.AVAILABILITY_PRIVATE_V1_JSON})
    void testTheOwnerReadsACoveredPeriodAReservationUses(final String type) throws Exception {
        // 1.Arrange
        final long periodId = insertPeriod(5, 10, 0);
        reserve(periodId, 5, 6, "finished");
        insertPeriod(1, 20, 1);

        // 2.Act
        final MockHttpServletResponse response =
                api.get(availabilityPath(periodId), type, ApiHttpClient.basic(OWNER, PASSWORD));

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

    /** The path the API gives for days 5 to 8 withdrawn from a longer period. */
    private String withdrawnPath() throws Exception {
        insertPeriod(1, 20, 0);
        return pathOf(postWithdrawal(month.atDay(5).toString(), month.atDay(8).toString()).getHeader("Location"));
    }

    private MockHttpServletResponse postWithdrawal(final String startDate, final String endDate) throws Exception {
        return postAvailability("{\"kind\": \"withdrawn\", \"startDate\": \"" + startDate
                + "\", \"endDate\": \"" + endDate + "\"}");
    }

    private MockHttpServletResponse getPrivate(final String path) throws Exception {
        return api.get(path, VndMediaType.AVAILABILITY_PRIVATE_V1_JSON, ApiHttpClient.basic(OWNER, PASSWORD));
    }
}
