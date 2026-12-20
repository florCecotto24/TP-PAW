package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * A user, car or reservation changed between the time the request read it and the time it wrote it
 * ({@code @Version} check). The write is rolled back and the client gets {@code 409}, as for any conflict with
 * the current state: it reloads and tries again. Never exposes the database message.
 */
@Provider
@Component
public final class OptimisticLockingFailureExceptionMapper
        implements ExceptionMapper<OptimisticLockingFailureException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(OptimisticLockingFailureExceptionMapper.class);

    private final LocaleMessages localeMessages;

    @Autowired
    public OptimisticLockingFailureExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final OptimisticLockingFailureException exception) {
        LOGGER.atInfo().setCause(exception).log("Concurrent modification -> 409");
        final int status = Response.Status.CONFLICT.getStatusCode();
        return Response.status(status)
                .type(ErrorDto.mediaType())
                .entity(ErrorDto.of(status, MessageKeys.ERROR_CONFLICT, localeMessages.msg(MessageKeys.ERROR_CONFLICT)))
                .build();
    }
}
