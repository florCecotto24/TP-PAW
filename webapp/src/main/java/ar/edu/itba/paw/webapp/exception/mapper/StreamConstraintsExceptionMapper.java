package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.exc.StreamConstraintsException;

import ar.edu.itba.paw.webapp.util.LocaleMessages;

@Provider
@Component
public final class StreamConstraintsExceptionMapper implements ExceptionMapper<StreamConstraintsException> {

    private final LocaleMessages localeMessages;

    @Autowired
    public StreamConstraintsExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final StreamConstraintsException exception) {
        return MalformedJsonResponse.of(exception, localeMessages);
    }
}
