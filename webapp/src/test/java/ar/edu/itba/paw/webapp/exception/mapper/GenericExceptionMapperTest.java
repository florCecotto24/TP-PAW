package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class GenericExceptionMapperTest {

    private static final String INTERNAL_DETAIL = "relation \"users\" does not exist at jdbc:postgresql://db";

    private GenericExceptionMapper mapper;

    @BeforeEach
    void setUp() {
        final StaticMessageSource source = new StaticMessageSource();
        source.addMessage(MessageKeys.ERROR_UNEXPECTED, LocaleContextHolder.getLocale(), "Something went wrong");
        mapper = new GenericExceptionMapper(new LocaleMessages(source));
    }

    @Test
    void testAnUnexpectedFailureIsA500() {
        // 1.Arrange
        final Exception failure = new IllegalStateException(INTERNAL_DETAIL);

        // 2.Act
        final Response response = mapper.toResponse(failure);

        // 3.Assert
        Assertions.assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response.getStatus());
    }

    @Test
    void testTheAnswerIsAnErrorDtoWithTheUnexpectedCode() {
        // 1.Arrange
        final Exception failure = new IllegalStateException(INTERNAL_DETAIL);

        // 2.Act
        final Response response = mapper.toResponse(failure);

        // 3.Assert
        final ErrorDto body = (ErrorDto) response.getEntity();
        Assertions.assertEquals(ErrorDto.mediaType(), response.getMediaType().toString());
        Assertions.assertEquals(MessageKeys.ERROR_UNEXPECTED, body.getCode());
        Assertions.assertEquals(500, body.getStatus());
    }

    @Test
    void testTheMessageOfTheFailureIsNotInTheBody() {
        // 1.Arrange
        final Exception failure = new IllegalStateException(INTERNAL_DETAIL);

        // 2.Act
        final Response response = mapper.toResponse(failure);

        // 3.Assert
        final ErrorDto body = (ErrorDto) response.getEntity();
        Assertions.assertEquals("Something went wrong", body.getMessage());
        Assertions.assertFalse(body.getMessage().contains(INTERNAL_DETAIL));
        Assertions.assertFalse(body.getCode().contains(INTERNAL_DETAIL));
    }

    @Test
    void testAFailureWithoutAMessageIsAlsoA500() {
        // 1.Arrange
        final Exception failure = new NullPointerException();

        // 2.Act
        final Response response = mapper.toResponse(failure);

        // 3.Assert
        Assertions.assertEquals(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response.getStatus());
    }
}
