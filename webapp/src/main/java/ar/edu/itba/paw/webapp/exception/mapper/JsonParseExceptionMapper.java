package ar.edu.itba.paw.webapp.exception.mapper;

import javax.annotation.Priority;
import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.springframework.beans.factory.annotation.Autowired;

import com.fasterxml.jackson.core.JsonParseException;

import ar.edu.itba.paw.webapp.util.LocaleMessages;

/** Not a Spring bean: Jersey ignores {@code @Priority} on those, and this must beat Jackson's plain-text mapper. */
@Provider
@Priority(1)
public final class JsonParseExceptionMapper implements ExceptionMapper<JsonParseException> {

    private final LocaleMessages localeMessages;

    @Autowired
    public JsonParseExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final JsonParseException exception) {
        return MalformedJsonResponse.of(exception, localeMessages);
    }
}
