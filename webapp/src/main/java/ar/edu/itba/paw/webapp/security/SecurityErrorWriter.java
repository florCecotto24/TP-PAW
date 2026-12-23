package ar.edu.itba.paw.webapp.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import javax.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * Writes the 400, 401, 403, 429 and 500 the security filters answer before Jersey runs, as the same {@link ErrorDto}
 * the exception mappers return, serialized with the application's {@link ObjectMapper}.
 *
 * The message is resolved in the request's language ({@code RydenLocaleFilter} runs before security).
 */
@Component
public final class SecurityErrorWriter {

    private final ObjectMapper objectMapper;
    private final LocaleMessages localeMessages;

    @Autowired
    public SecurityErrorWriter(final ObjectMapper objectMapper, final LocaleMessages localeMessages) {
        this.objectMapper = objectMapper;
        this.localeMessages = localeMessages;
    }

    /** 400: the firewall of the security chain rejected the path or the verb. */
    public void badRequest(final HttpServletResponse response, final String code, final String messageKey)
            throws IOException {
        write(response, HttpServletResponse.SC_BAD_REQUEST, code, messageKey);
    }

    /** 401 with the given {@code WWW-Authenticate} challenge (RFC 7235 §4.1 requires one on every 401). */
    public void unauthorized(final HttpServletResponse response, final String challenge,
                             final String code, final String messageKey) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, challenge);
        write(response, HttpServletResponse.SC_UNAUTHORIZED, code, messageKey);
    }

    /** 403: the caller is authenticated, so no challenge. */
    public void forbidden(final HttpServletResponse response, final String code, final String messageKey)
            throws IOException {
        write(response, HttpServletResponse.SC_FORBIDDEN, code, messageKey);
    }

    /** 429 with {@code Retry-After} in seconds. */
    public void tooManyRequests(final HttpServletResponse response, final String code, final String messageKey,
                                final long retryAfterSeconds) throws IOException {
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        write(response, 429, code, messageKey);
    }

    /** 500: unexpected failure inside a security filter before Jersey runs. */
    public void internalServerError(final HttpServletResponse response, final String code, final String messageKey)
            throws IOException {
        write(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, code, messageKey);
    }

    private void write(final HttpServletResponse response, final int status,
                       final String code, final String messageKey) throws IOException {
        response.setStatus(status);
        // The message is in the request's language.
        response.addHeader(HttpHeaders.VARY, HttpHeaders.ACCEPT_LANGUAGE);
        response.setContentType(VndMediaType.ERROR_V1_JSON);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), ErrorDto.of(status, code, localeMessages.msg(messageKey)));
    }
}
