package ar.edu.itba.paw.webapp.i18n;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import javax.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.util.rules.SupportedLocales;
import ar.edu.itba.paw.services.user.UserLocaleService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * UI locale resolver. Priority:
 * <ol>
 *   <li>The request's {@code Accept-Language}, when it names a supported language.</li>
 *   <li>The signed-in user's {@code latest_locale} when present and supported.</li>
 *   <li>Spanish as the application default.</li>
 * </ol>
 * No cookie takes part: the SPA sends its language in {@code Accept-Language}, and a signed-in user's choice is
 * stored with {@code PATCH /users/{id}}. Every localized answer carries {@code Vary: Accept-Language}.
 */
public final class RydenLocaleResolver {

    private final UserLocaleService userLocaleService;

    public RydenLocaleResolver(final UserLocaleService userLocaleService) {
        this.userLocaleService = Objects.requireNonNull(userLocaleService, "userLocaleService");
    }

    @NonNull
    public Locale resolveLocale(@NonNull final HttpServletRequest request) {
        final Optional<Locale> fromHeader = readAcceptLanguage(request);
        if (fromHeader.isPresent()) {
            return fromHeader.get();
        }
        final Optional<Locale> fromUser = currentAuthenticatedUserId()
                .flatMap(userLocaleService::findUserPreferredLocale);
        return fromUser.orElse(SupportedLocales.DEFAULT);
    }

    private static Optional<Locale> readAcceptLanguage(final HttpServletRequest request) {
        final String header = request.getHeader(HttpHeaders.ACCEPT_LANGUAGE);
        if (header == null || header.isBlank()) {
            return Optional.empty();
        }
        try {
            for (final Locale.LanguageRange range : Locale.LanguageRange.parse(header)) {
                final Optional<Locale> supported = SupportedLocales.parse(range.getRange());
                if (supported.isPresent()) {
                    return supported;
                }
            }
        } catch (final IllegalArgumentException malformedHeader) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static Optional<Long> currentAuthenticatedUserId() {
        final Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        if (auth.getPrincipal() instanceof RydenUserDetails principal) {
            return Optional.of(principal.getUserId());
        }
        return Optional.empty();
    }
}
