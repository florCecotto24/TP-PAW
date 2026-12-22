package ar.edu.itba.paw.webapp.exception.mapper;

import java.util.List;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.glassfish.jersey.server.ParamException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * Maps a path parameter of the wrong type to a 404 {@code error.v1+json}, since it names no resource, and an invalid
 * query, header or form parameter to a 400 {@code validation-error.v1+json}.
 */
@Provider
@Component
public final class ParamExceptionMapper implements ExceptionMapper<ParamException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(ParamExceptionMapper.class);

    private final LocaleMessages localeMessages;

    @Autowired
    public ParamExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final ParamException exception) {
        LOGGER.atDebug()
                .setCause(exception)
                .addArgument(exception.getParameterName())
                .log("ParamException parameter={}");
        if (exception instanceof ParamException.PathParamException) {
            // A path segment of the wrong type names no resource.
            final Response.Status status = Response.Status.NOT_FOUND;
            return Response.status(status)
                    .type(ErrorDto.mediaType())
                    .entity(ErrorDto.of(status.getStatusCode(), MessageKeys.ERROR_NOT_FOUND,
                            localeMessages.msg(MessageKeys.ERROR_NOT_FOUND)))
                    .build();
        }
        final String message = localeMessages.msg(MessageKeys.ERROR_INVALID_REQUEST_PARAMETER);
        final ValidationErrorDto body = new ValidationErrorDto();
        body.setMessage(message);
        final ValidationErrorDto.FieldError fieldError = new ValidationErrorDto.FieldError();
        fieldError.setField(exception.getParameterName());
        fieldError.setMessage(message);
        body.setErrors(List.of(fieldError));
        return Response.status(Response.Status.BAD_REQUEST)
                .type(ValidationErrorDto.mediaType())
                .entity(body)
                .build();
    }
}
