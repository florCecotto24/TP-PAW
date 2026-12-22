package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;

import org.glassfish.jersey.server.ParamException.PathParamException;
import org.glassfish.jersey.server.ParamException.QueryParamException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class ParamExceptionMapperTest {

    private ParamExceptionMapper mapper;

    @BeforeEach
    void setUp() {
        final StaticMessageSource source = new StaticMessageSource();
        source.addMessage(
                MessageKeys.ERROR_INVALID_REQUEST_PARAMETER, LocaleContextHolder.getLocale(), "Invalid parameter");
        source.addMessage(MessageKeys.ERROR_NOT_FOUND, LocaleContextHolder.getLocale(), "Not found");
        mapper = new ParamExceptionMapper(new LocaleMessages(source));
    }

    @Test
    void testAnInvalidParameterIsA400ValidationError() {
        // 1.Arrange
        final QueryParamException exception = new QueryParamException(new NumberFormatException(), "page", "1");

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
        Assertions.assertEquals(ValidationErrorDto.mediaType(), response.getMediaType().toString());
    }

    @Test
    void testTheErrorNamesTheParameterThatFailed() {
        // 1.Arrange
        final QueryParamException exception = new QueryParamException(new NumberFormatException(), "pageSize", null);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        final ValidationErrorDto body = (ValidationErrorDto) response.getEntity();
        Assertions.assertEquals(1, body.getErrors().size());
        Assertions.assertEquals("pageSize", body.getErrors().get(0).getField());
        Assertions.assertEquals("Invalid parameter", body.getErrors().get(0).getMessage());
    }

    @Test
    void testAPathParameterOfTheWrongTypeIsA404() {
        // 1.Arrange — /cars/abc
        final PathParamException exception = new PathParamException(new NumberFormatException(), "id", null);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NOT_FOUND.getStatusCode(), response.getStatus());
    }

    @Test
    void testTheWrongPathParameterGetsTheNotFoundError() {
        // 1.Arrange
        final PathParamException exception = new PathParamException(new NumberFormatException(), "id", null);

        // 2.Act
        final Response response = mapper.toResponse(exception);

        // 3.Assert
        Assertions.assertEquals(MessageKeys.ERROR_NOT_FOUND, ((ErrorDto) response.getEntity()).getCode());
    }
}
