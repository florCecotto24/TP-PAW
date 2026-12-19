package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.Provider;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.webapp.exception.PayloadTooLargeException;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

@Provider
@Component
public final class PayloadTooLargeExceptionMapper extends TypedRydenExceptionMapper<PayloadTooLargeException> {

    @Autowired
    public PayloadTooLargeExceptionMapper(final LocaleMessages localeMessages) {
        super(localeMessages, Response.Status.REQUEST_ENTITY_TOO_LARGE);
    }
}
