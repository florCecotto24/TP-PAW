package ar.edu.itba.paw.webapp.exception.mapper;

import javax.annotation.Priority;
import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.springframework.beans.factory.annotation.Autowired;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonMappingException;

import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * Only a failure while reading the request is the client's fault; one while writing a response is a 500.
 * Not a Spring bean: Jersey ignores {@code @Priority} on those, and this must beat Jackson's plain-text mapper.
 */
@Provider
@Priority(1)
public final class JsonMappingExceptionMapper implements ExceptionMapper<JsonMappingException> {

    private final LocaleMessages localeMessages;
    private final GenericExceptionMapper unexpectedFailure;

    @Autowired
    public JsonMappingExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
        this.unexpectedFailure = new GenericExceptionMapper(localeMessages);
    }

    @Override
    public Response toResponse(final JsonMappingException exception) {
        if (!(exception.getProcessor() instanceof JsonParser)) {
            return unexpectedFailure.toResponse(exception);
        }
        return MalformedJsonResponse.of(exception, localeMessages);
    }
}
