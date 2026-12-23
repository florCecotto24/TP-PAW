package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.glassfish.jersey.message.internal.HeaderValueException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * A request header Jersey cannot read ({@code Accept}, {@code If-None-Match}, …) is the client's mistake: 400
 * {@code error.v1+json}. A header of the response that cannot be written stays a 500.
 */
@Provider
@Component
public final class HeaderValueExceptionMapper implements ExceptionMapper<HeaderValueException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(HeaderValueExceptionMapper.class);

    private final LocaleMessages localeMessages;

    @Autowired
    public HeaderValueExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final HeaderValueException exception) {
        final boolean fromClient = exception.getContext() == HeaderValueException.Context.INBOUND;
        final Response.Status status = fromClient ? Response.Status.BAD_REQUEST : Response.Status.INTERNAL_SERVER_ERROR;
        final String code = fromClient ? MessageKeys.ERROR_INVALID_REQUEST_PARAMETER : MessageKeys.ERROR_UNEXPECTED;
        if (fromClient) {
            LOGGER.atDebug().setCause(exception).log("Unreadable request header");
        } else {
            LOGGER.atError().setCause(exception).log("Unwritable response header");
        }
        return Response.status(status)
                .type(ErrorDto.mediaType())
                .entity(ErrorDto.of(status.getStatusCode(), code, localeMessages.msg(code)))
                .build();
    }
}
