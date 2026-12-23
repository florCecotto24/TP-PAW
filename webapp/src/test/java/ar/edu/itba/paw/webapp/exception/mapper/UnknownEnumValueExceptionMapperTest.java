package ar.edu.itba.paw.webapp.exception.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.exception.UnknownEnumValueException;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

class UnknownEnumValueExceptionMapperTest {

    private UnknownEnumValueExceptionMapper mapper;

    @BeforeEach
    void setUp() {
        final StaticMessageSource source = new StaticMessageSource();
        source.addMessage(
                MessageKeys.ERROR_INVALID_REQUEST_PARAMETER, LocaleContextHolder.getLocale(), "Invalid parameter");
        mapper = new UnknownEnumValueExceptionMapper(new LocaleMessages(source));
    }

    @Test
    void testAnUnknownEnumValueIsABadRequest() {
        // 1.Arrange / 2.Act
        final Response response = mapper.toResponse(UnknownEnumValueException.of(Car.Type.class));

        // 3.Assert
        assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    void testTheErrorNamesNoInternalType() {
        // 1.Arrange / 2.Act
        final Response response = mapper.toResponse(UnknownEnumValueException.of(Car.Type.class));

        // 3.Assert
        assertEquals("Invalid parameter", ((ErrorDto) response.getEntity()).getMessage());
    }
}
