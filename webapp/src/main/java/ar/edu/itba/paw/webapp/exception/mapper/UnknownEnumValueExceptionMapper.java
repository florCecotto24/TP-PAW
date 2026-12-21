package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.exception.UnknownEnumValueException;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/** Maps a value outside a REST enum, in a filter or a body, to a 400 {@code error.v1+json}. */
@Provider
@Component
public final class UnknownEnumValueExceptionMapper implements ExceptionMapper<UnknownEnumValueException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(UnknownEnumValueExceptionMapper.class);

    private final LocaleMessages localeMessages;

    @Autowired
    public UnknownEnumValueExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final UnknownEnumValueException exception) {
        LOGGER.atDebug().setCause(exception).log("Unknown enum value in the request");
        final Response.Status status = Response.Status.BAD_REQUEST;
        return Response.status(status)
                .type(ErrorDto.mediaType())
                .entity(ErrorDto.of(status.getStatusCode(), MessageKeys.ERROR_INVALID_REQUEST_PARAMETER,
                        localeMessages.msg(MessageKeys.ERROR_INVALID_REQUEST_PARAMETER)))
                .build();
    }
}
