package ar.edu.itba.paw.webapp.exception.mapper;

import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.user.SessionRevokedException;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/** The same 401 {@code JwtAuthenticationFilter} answers to a token whose password version is old. */
@Provider
@Component
public final class SessionRevokedExceptionMapper implements ExceptionMapper<SessionRevokedException> {

    private final LocaleMessages localeMessages;

    @Autowired
    public SessionRevokedExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final SessionRevokedException exception) {
        final Response.Status status = Response.Status.UNAUTHORIZED;
        return Response.status(status)
                .type(ErrorDto.mediaType())
                .entity(ErrorDto.of(status.getStatusCode(), "invalid_token", localeMessages.msg(exception)))
                .header(HttpHeaders.WWW_AUTHENTICATE, BearerChallenge.INVALID_TOKEN)
                .build();
    }
}
