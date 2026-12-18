package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.JsonProcessingException;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * The answer to a request body that is not valid JSON, or whose values do not fit the expected types:
 * {@code 400} with the project's error type. Never exposes the Jackson message, class names or the
 * line and column of the failure.
 */
final class MalformedJsonResponse {

    private static final Logger LOGGER = LoggerFactory.getLogger(MalformedJsonResponse.class);

    private MalformedJsonResponse() {
    }

    static Response of(final JsonProcessingException exception, final LocaleMessages localeMessages) {
        LOGGER.atDebug().setCause(exception).log("Malformed JSON request body");
        final String code = MessageKeys.ERROR_MALFORMED_JSON;
        return Response.status(Response.Status.BAD_REQUEST)
                .type(ErrorDto.mediaType())
                .entity(ErrorDto.of(Response.Status.BAD_REQUEST.getStatusCode(), code, localeMessages.msg(code)))
                .build();
    }
}
