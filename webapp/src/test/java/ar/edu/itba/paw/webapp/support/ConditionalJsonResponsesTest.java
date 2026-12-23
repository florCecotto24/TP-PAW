package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;

import javax.ws.rs.core.EntityTag;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;

class ConditionalJsonResponsesTest {

    private static final OffsetDateTime UPDATED_AT = OffsetDateTime.parse("2026-07-12T12:34:56-03:00");

    @Test
    void testOkOrNotModifiedReturns200WithEtagWhenPreconditionsFail() {
        // 1.Arrange
        final Request request = mock(Request.class);
        final EntityTag tag = new EntityTag("car-7-detail-1700000000000");
        when(request.evaluatePreconditions(tag)).thenReturn(null);

        // 2.Act
        final Response response = ConditionalJsonResponses.okOrNotModified(
                request,
                tag.getValue(),
                "application/vnd.paw.car.v1+json",
                () -> "{\"plate\":\"ABC123\"}");

        // 3.Assert
        assertEquals(200, response.getStatus());
        assertEquals(tag, response.getEntityTag());
        assertEquals("application/vnd.paw.car.v1+json", response.getMediaType().toString());
        assertEquals("Accept", response.getHeaderString(HttpHeaders.VARY));
        assertEquals("{\"plate\":\"ABC123\"}", response.getEntity());
    }

    @Test
    void testOkOrNotModifiedReturns304WithoutBodyWhenPreconditionsMatch() {
        // 1.Arrange
        final Request request = mock(Request.class);
        final EntityTag tag = new EntityTag("car-7-detail-1700000000000");
        when(request.evaluatePreconditions(tag)).thenReturn(Response.notModified());

        // 2.Act
        final Response response = ConditionalJsonResponses.okOrNotModified(
                request,
                tag.getValue(),
                "application/vnd.paw.car.v1+json",
                () -> "{\"plate\":\"ABC123\"}");

        // 3.Assert — 304 carries no body, which already proves the supplier's value was not used
        assertEquals(304, response.getStatus());
        assertNull(response.getEntity());
        assertEquals("Accept", response.getHeaderString(HttpHeaders.VARY));
    }

    @Test
    void testCarRepresentationVersionsUsesUpdatedAtMillisTheCoverAndTheModel() {
        // 1.Arrange
        final Car car = carUpdatedAt(UPDATED_AT);

        // 2.Act
        final String tag = CarRepresentationVersions.etagValue(car, CarRepresentationVersions.SUMMARY, 7L);

        // 3.Assert
        assertEquals("car-12-summary-" + UPDATED_AT.toInstant().toEpochMilli() + "-7-4", tag);
    }

    @Test
    void testCarRepresentationVersionsSaysWhenTheCarHasNoCover() {
        // 1.Arrange
        final Car car = carUpdatedAt(UPDATED_AT);

        // 2.Act
        final String tag = CarRepresentationVersions.etagValue(car, CarRepresentationVersions.DETAIL, null);

        // 3.Assert
        assertEquals("car-12-detail-" + UPDATED_AT.toInstant().toEpochMilli() + "-none-4", tag);
    }

    private static Car carUpdatedAt(final OffsetDateTime updatedAt) {
        final Car car = mock(Car.class);
        when(car.getId()).thenReturn(12L);
        when(car.getUpdatedAt()).thenReturn(updatedAt);
        final CarModel model = mock(CarModel.class);
        when(model.getId()).thenReturn(4L);
        when(car.getCarModel()).thenReturn(Optional.of(model));
        return car;
    }
}
