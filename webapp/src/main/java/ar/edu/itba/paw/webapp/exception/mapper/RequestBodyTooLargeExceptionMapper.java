package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.exception.PayloadTooLargeException;
import ar.edu.itba.paw.webapp.exception.RequestBodyTooLargeException;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

@Provider
@Component
public final class RequestBodyTooLargeExceptionMapper implements ExceptionMapper<RequestBodyTooLargeException> {

    private final LocaleMessages localeMessages;

    @Autowired
    public RequestBodyTooLargeExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final RequestBodyTooLargeException exception) {
        return RydenExceptionResponseSupport.toResponse(
                new PayloadTooLargeException(MessageKeys.ERROR_PAYLOAD_TOO_LARGE),
                Response.Status.REQUEST_ENTITY_TOO_LARGE,
                localeMessages);
    }
}
