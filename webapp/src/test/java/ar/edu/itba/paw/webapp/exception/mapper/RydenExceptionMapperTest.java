package ar.edu.itba.paw.webapp.exception.mapper;

import java.time.Duration;

import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.exception.RequestBodyTooLargeException;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class RydenExceptionMapperTest {

    private LocaleMessages messages;

    @BeforeEach
    void setUp() {
        messages = new LocaleMessages(new StaticMessageSource());
    }

    @Test
    void testTheStatusComesFromTheTypeOfTheException() {
        // 1.Arrange
        final RydenExceptionMapper mapper = new RydenExceptionMapper(messages);

        // 2.Act
        final Response response = mapper.toResponse(new CarNotFoundException(3L));

        // 3.Assert
        Assertions.assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());
        Assertions.assertEquals(MessageKeys.CAR_NOT_FOUND, ((ErrorDto) response.getEntity()).getCode());
    }

    @Test
    void testTooManyCodeAttemptsAsksToRetryAfterTheWindow() {
        // 1.Arrange
        final RydenExceptionMapper mapper = new RydenExceptionMapper(messages);

        // 2.Act
        final Response response = mapper.toResponse(new OtpAttemptsExceededException(Duration.ofSeconds(90)));

        // 3.Assert
        Assertions.assertEquals("90", response.getHeaderString(HttpHeaders.RETRY_AFTER));
    }

    @Test
    void testAnExceptionWithoutAWaitDoesNotSendRetryAfter() {
        // 1.Arrange
        final RydenExceptionMapper mapper = new RydenExceptionMapper(messages);

        // 2.Act
        final Response response = mapper.toResponse(new CarNotFoundException(3L));

        // 3.Assert
        Assertions.assertNull(response.getHeaderString(HttpHeaders.RETRY_AFTER));
    }

    @Test
    void testABodyOverTheLimitIsA413WithThePayloadTooLargeCode() {
        // 1.Arrange
        final RequestBodyTooLargeExceptionMapper mapper = new RequestBodyTooLargeExceptionMapper(messages);

        // 2.Act
        final Response response = mapper.toResponse(new RequestBodyTooLargeException());

        // 3.Assert
        Assertions.assertEquals(Response.Status.REQUEST_ENTITY_TOO_LARGE.getStatusCode(), response.getStatus());
        Assertions.assertEquals(MessageKeys.ERROR_PAYLOAD_TOO_LARGE, ((ErrorDto) response.getEntity()).getCode());
        Assertions.assertEquals(ErrorDto.mediaType(), response.getMediaType().toString());
    }
}
