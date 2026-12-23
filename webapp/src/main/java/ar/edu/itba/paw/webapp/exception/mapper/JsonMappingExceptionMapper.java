package ar.edu.itba.paw.webapp.exception.mapper;

import javax.annotation.Priority;
import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ValidationErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * Only a failure while reading the request is the client's fault; one while writing a response is a 500.
 * Not a Spring bean: Jersey ignores {@code @Priority} on those, and this must beat Jackson's plain-text mapper.
 */
@Provider
@Priority(1)
public final class JsonMappingExceptionMapper implements ExceptionMapper<JsonMappingException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(JsonMappingExceptionMapper.class);

    private final LocaleMessages localeMessages;
    private final GenericExceptionMapper unexpectedFailure;

    @Autowired
    public JsonMappingExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
        this.unexpectedFailure = new GenericExceptionMapper(localeMessages);
    }

    @Override
    public Response toResponse(final JsonMappingException exception) {
        // A value over the read limits arrives wrapped, in an exception that does not carry the parser.
        if (!(exception.getProcessor() instanceof JsonParser)
                && !(exception.getCause() instanceof StreamConstraintsException)) {
            return unexpectedFailure.toResponse(exception);
        }
        if (exception instanceof UnrecognizedPropertyException unknown) {
            return unknownFieldResponse(unknown);
        }
        return MalformedJsonResponse.of(exception, localeMessages);
    }

    /** A field that the body does not take, such as a read-only one of the representation, is named. */
    private Response unknownFieldResponse(final UnrecognizedPropertyException unknown) {
        LOGGER.atDebug().setCause(unknown).log("Unknown field in the request body");
        return Response.status(Response.Status.BAD_REQUEST)
                .type(ValidationErrorDto.mediaType())
                .entity(ValidationErrorDto.ofField(
                        unknown.getPropertyName(),
                        localeMessages.msg(MessageKeys.ERROR_UNKNOWN_FIELD),
                        localeMessages.msg(MessageKeys.ERROR_VALIDATION_FAILED)))
                .build();
    }
}
