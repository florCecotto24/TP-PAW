package ar.edu.itba.paw.webapp.exception.mapper;

import java.util.Locale;

import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MultivaluedMap;
import javax.ws.rs.core.Response;
import javax.ws.rs.ext.ExceptionMapper;
import javax.ws.rs.ext.Provider;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.webapp.dto.rest.ErrorDto;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * Catch-all for {@link WebApplicationException} subtypes thrown directly by controllers/support
 * classes ({@code ForbiddenException}, {@code NotFoundException}, {@code BadRequestException},
 * {@code NotAuthorizedException}, {@code NotAllowedException}, ...) that don't have a more
 * specific mapper. Without this, Jersey lets the container render its default HTML error page
 * for them instead of {@code application/vnd.paw.error.v1+json}.
 *
 * Only known message keys are exposed. Exception text from Jersey, parsers, or libraries remains
 * in the diagnostic log; responses use the generic localized HTTP-status message instead.
 */
@Provider
@Component
public final class WebApplicationExceptionMapper implements ExceptionMapper<WebApplicationException> {

    private static final Logger LOGGER = LoggerFactory.getLogger(WebApplicationExceptionMapper.class);

    private final LocaleMessages localeMessages;

    @Autowired
    public WebApplicationExceptionMapper(final LocaleMessages localeMessages) {
        this.localeMessages = localeMessages;
    }

    @Override
    public Response toResponse(final WebApplicationException exception) {
        final Response original = exception.getResponse();
        Response.Status status = Response.Status.fromStatusCode(original.getStatus());
        if (status == null) {
            status = Response.Status.INTERNAL_SERVER_ERROR;
        }
        // Jersey often wraps multipart/parse failures as a bare BadRequestException
        // ("HTTP 400 Bad Request"); log the cause so local debugging can see why.
        if (exception.getCause() != null) {
            LOGGER.atDebug()
                    .setCause(exception.getCause())
                    .setMessage("{} status={} message={} cause={}")
                    .addArgument(exception.getClass().getSimpleName())
                    .addArgument(status.getStatusCode())
                    .addArgument(exception.getMessage())
                    .addArgument(exception.getCause().toString())
                    .log();
        } else {
            LOGGER.atDebug()
                    .setMessage("{} status={} message={}")
                    .addArgument(exception.getClass().getSimpleName())
                    .addArgument(status.getStatusCode())
                    .addArgument(exception.getMessage())
                    .log();
        }

        String code = statusSlug(status);
        String message = localizedHttpStatusMessage(status);
        final String exceptionMessage = exception.getMessage();
        if (looksLikeMessageCode(exceptionMessage)) {
            final String localized = localeMessages.msg(exceptionMessage);
            if (!localized.equals(exceptionMessage)) {
                code = exceptionMessage;
                message = localized;
            }
        }

        final Response.ResponseBuilder builder = Response.status(status)
                .type(ErrorDto.mediaType())
                .entity(ErrorDto.of(status.getStatusCode(), code, message));
        copyChallengeHeaders(original.getHeaders(), builder);
        if (status == Response.Status.UNAUTHORIZED && !original.getHeaders().containsKey(HttpHeaders.WWW_AUTHENTICATE)) {
            builder.header(HttpHeaders.WWW_AUTHENTICATE, BearerChallenge.DEFAULT);
        }
        return builder.build();
    }

    /** Preserves headers the throw site set on the original response (e.g. {@code Allow}, {@code WWW-Authenticate}). */
    private static void copyChallengeHeaders(
            final MultivaluedMap<String, Object> originalHeaders,
            final Response.ResponseBuilder builder) {
        originalHeaders.forEach((name, values) -> values.forEach(value -> builder.header(name, value)));
    }

    private static boolean looksLikeMessageCode(final String message) {
        return message != null && message.indexOf(' ') < 0 && message.indexOf('.') > 0;
    }

    private static String statusSlug(final Response.Status status) {
        return status.name().toLowerCase(Locale.ROOT);
    }

    private String localizedHttpStatusMessage(final Response.Status status) {
        final String key = switch (status) {
            case UNAUTHORIZED -> "error.unauthorized";
            case FORBIDDEN -> "error.forbidden";
            case NOT_FOUND -> "error.notFound";
            case BAD_REQUEST -> "error.invalidRequestParameter";
            case METHOD_NOT_ALLOWED -> MessageKeys.ERROR_METHOD_NOT_ALLOWED;
            case NOT_ACCEPTABLE -> MessageKeys.ERROR_NOT_ACCEPTABLE;
            case UNSUPPORTED_MEDIA_TYPE -> MessageKeys.ERROR_UNSUPPORTED_MEDIA_TYPE;
            default -> null;
        };
        if (key == null) {
            return status.getReasonPhrase();
        }
        final String localized = localeMessages.msg(key);
        return localized.equals(key) ? status.getReasonPhrase() : localized;
    }
}
