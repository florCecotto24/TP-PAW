package ar.edu.itba.paw.webapp.exception.mapper;

import javax.validation.ConstraintViolationException;
import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/** Maps a failed {@code @Valid} to a 400 {@code validation-error.v1+json} in the language of the request. */
@Provider
@Component
public final class ConstraintViolationExceptionMapper implements ExceptionMapper<ConstraintViolationException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConstraintViolationExceptionMapper.class);

    private final LocaleMessages localeMessages;

    @Autowired
    public ConstraintViolationExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final ConstraintViolationException exception) {
        LOGGER.atDebug()
                .addArgument(exception.getConstraintViolations())
                .log("ConstraintViolationException: {}");
        final ValidationErrorDto body = ValidationErrorDto.fromConstraintViolations(
                exception.getConstraintViolations(), localeMessages.msg(MessageKeys.ERROR_VALIDATION_FAILED));
        return Response.status(Response.Status.BAD_REQUEST)
                .type(ValidationErrorDto.mediaType())
                .entity(body)
                .build();
    }
}
