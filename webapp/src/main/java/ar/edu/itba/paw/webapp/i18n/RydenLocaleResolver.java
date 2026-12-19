package ar.edu.itba.paw.webapp.i18n;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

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
 *   <li>The {@code RYDEN_LOCALE} cookie set by the language toggle (anonymous visitors).</li>
 *   <li>Spanish as the application default.</li>
 * </ol>
 * {@link #setLocale(HttpServletRequest, HttpServletResponse, Locale)} writes the cookie for anonymous visitors;
 * persisting the choice into {@code latest_locale} happens at the controller layer.
 */
public final class RydenLocaleResolver {

    public static final String COOKIE_NAME = "RYDEN_LOCALE";
    private static final int COOKIE_MAX_AGE_SECONDS = (int) Duration.ofDays(365).toSeconds();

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
        if (fromUser.isPresent()) {
            return fromUser.get();
        }
        final Locale fromCookie = readCookieLocale(request);
        return SupportedLocales.ALL.contains(fromCookie) ? fromCookie : SupportedLocales.DEFAULT;
    }

    public void setLocale(
            @NonNull final HttpServletRequest request,
            final HttpServletResponse response,
            final Locale locale) {
        if (response == null) {
            return;
        }
        final Cookie cookie = new Cookie(COOKIE_NAME, locale != null ? locale.toLanguageTag() : "");
        cookie.setPath("/");
        cookie.setMaxAge(locale != null ? COOKIE_MAX_AGE_SECONDS : 0);
        response.addCookie(cookie);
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

    private static Locale readCookieLocale(final HttpServletRequest request) {
        final Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return SupportedLocales.DEFAULT;
        }
        for (final Cookie cookie : cookies) {
            if (!COOKIE_NAME.equals(cookie.getName())) {
                continue;
            }
            final String value = cookie.getValue();
            if (value == null || value.isBlank()) {
                return SupportedLocales.DEFAULT;
            }
            return Locale.forLanguageTag(value);
        }
        return SupportedLocales.DEFAULT;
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
