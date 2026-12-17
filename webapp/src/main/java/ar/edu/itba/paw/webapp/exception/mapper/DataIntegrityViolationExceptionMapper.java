package ar.edu.itba.paw.webapp.exception.mapper;

import java.sql.SQLException;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * Database constraint violations that no service turned into a domain error (for example, a race that
 * only shows up at commit). They are client errors, so 4xx and never 500: a unique or foreign-key
 * violation conflicts with the current state ({@code 409}); other integrity or data errors (not null,
 * check, value too long) mean invalid data ({@code 400}). Never exposes the database message.
 */
@Provider
@Component
public final class DataIntegrityViolationExceptionMapper implements ExceptionMapper<DataIntegrityViolationException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(DataIntegrityViolationExceptionMapper.class);

    private static final String UNIQUE_VIOLATION = "23505";
    private static final String FOREIGN_KEY_VIOLATION = "23503";

    private final LocaleMessages localeMessages;

    @Autowired
    public DataIntegrityViolationExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final DataIntegrityViolationException exception) {
        final String sqlState = sqlStateOf(exception);
        final boolean conflict = sqlState == null
                || UNIQUE_VIOLATION.equals(sqlState)
                || FOREIGN_KEY_VIOLATION.equals(sqlState);
        final Response.Status status = conflict ? Response.Status.CONFLICT : Response.Status.BAD_REQUEST;
        final String code = conflict ? MessageKeys.ERROR_CONFLICT : MessageKeys.ERROR_INVALID_REQUEST_PARAMETER;
        LOGGER.atWarn()
                .setCause(exception)
                .addArgument(sqlState)
                .addArgument(status.getStatusCode())
                .log("Data integrity violation sqlState={} -> {}");
        return Response.status(status)
                .type(ErrorDto.mediaType())
                .entity(ErrorDto.of(status.getStatusCode(), code, localeMessages.msg(code)))
                .build();
    }

    /** SQLState of the first {@link SQLException} in the cause chain, or {@code null} when there is none. */
    static String sqlStateOf(final Throwable exception) {
        Throwable current = exception;
        while (current != null) {
            if (current instanceof SQLException sqlException && sqlException.getSQLState() != null) {
                return sqlException.getSQLState();
            }
            if (current.getCause() == current) {
                return null;
            }
            current = current.getCause();
        }
        return null;
    }
}
