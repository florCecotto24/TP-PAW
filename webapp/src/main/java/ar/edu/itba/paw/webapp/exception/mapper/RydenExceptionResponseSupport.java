package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;

import org.springframework.http.HttpHeaders;

import ar.edu.itba.paw.exception.RydenException;
import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/** Builds vendor {@link ErrorDto} responses for domain {@link RydenException} subtypes. */
public final class RydenExceptionResponseSupport {

    private RydenExceptionResponseSupport() {
    }

    public static Response toResponse(
            final RydenException exception,
            final Response.Status status,
            final LocaleMessages localeMessages) {
        final ErrorDto body = ErrorDto.of(
                status.getStatusCode(),
                exception.getMessageCode(),
                localeMessages.msg(exception));
        final Response.ResponseBuilder builder = Response.status(status)
                .type(ErrorDto.mediaType())
                .entity(body);
        if (status == Response.Status.UNAUTHORIZED) {
            builder.header(HttpHeaders.WWW_AUTHENTICATE, BearerChallenge.DEFAULT);
        }
        if (exception instanceof OtpAttemptsExceededException exceeded) {
            builder.header(HttpHeaders.RETRY_AFTER, exceeded.getRetryAfterSeconds());
        }
        return builder.build();
    }
}
