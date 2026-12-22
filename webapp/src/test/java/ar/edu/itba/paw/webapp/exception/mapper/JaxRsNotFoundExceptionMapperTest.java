package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class JaxRsNotFoundExceptionMapperTest {

    private JaxRsNotFoundExceptionMapper mapper;

    @BeforeEach
    void setUp() {
        final StaticMessageSource source = new StaticMessageSource();
        source.addMessage(MessageKeys.ERROR_NOT_FOUND, LocaleContextHolder.getLocale(), "Not found");
        source.addMessage(MessageKeys.CAR_NOT_FOUND, LocaleContextHolder.getLocale(), "No such car");
        mapper = new JaxRsNotFoundExceptionMapper(new LocaleMessages(source));
    }

    @Test
    void testAMessageCodeIsKeptAsTheCodeOfTheError() {
        // 1.Arrange
        final NotFoundException exception = new NotFoundException(MessageKeys.CAR_NOT_FOUND);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        final ErrorDto body = (ErrorDto) response.getEntity();
        Assertions.assertEquals(MessageKeys.CAR_NOT_FOUND, body.getCode());
        Assertions.assertEquals("No such car", body.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"HTTP 404 Not Found", "Resource missing", "nodots"})
    void testAnythingThatIsNotAMessageCodeBecomesTheGenericNotFound(final String message) {
        // 1.Arrange
        final NotFoundException exception = new NotFoundException(message);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        final ErrorDto body = (ErrorDto) response.getEntity();
        Assertions.assertEquals(MessageKeys.ERROR_NOT_FOUND, body.getCode());
        Assertions.assertEquals("Not found", body.getMessage());
    }

    @Test
    void testAKeyThatDoesNotResolveBecomesTheGenericNotFound() {
        // 1.Arrange
        final NotFoundException exception = new NotFoundException("car.somethingNobodyDefined");

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(MessageKeys.ERROR_NOT_FOUND, ((ErrorDto) response.getEntity()).getCode());
    }

    @Test
    void testTheAnswerIsA404ErrorDto() {
        // 1.Arrange
        final NotFoundException exception = new NotFoundException();

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());
        Assertions.assertEquals(ErrorDto.mediaType(), response.getMediaType().toString());
        Assertions.assertEquals(404, ((ErrorDto) response.getEntity()).getStatus());
    }
}
