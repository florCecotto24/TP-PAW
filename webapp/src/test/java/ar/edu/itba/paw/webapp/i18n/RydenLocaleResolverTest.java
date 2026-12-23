package ar.edu.itba.paw.webapp.i18n;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Locale;
import java.util.Optional;


import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.util.rules.SupportedLocales;
import ar.edu.itba.paw.services.user.UserLocaleService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

@ExtendWith(MockitoExtension.class)
class RydenLocaleResolverTest {

    private static final long USER_ID = 42L;

    @Mock private UserLocaleService userLocaleService;

    private RydenLocaleResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new RydenLocaleResolver(userLocaleService);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testResolveLocaleReturnsSpanishByDefaultForAnonymousUser() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken(
                        "anon",
                        "anonymousUser",
                        Collections.singletonList(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        final MockHttpServletRequest request = new MockHttpServletRequest();

        // 2.Act
        final Locale resolved = resolver.resolveLocale(request);

        // 3.Assert
        assertEquals(SupportedLocales.SPANISH, resolved);
    }

    @Test
    void testResolveLocaleHonoursSupportedAcceptLanguageForAnonymousUser() {
        // 1.Arrange
        SecurityContextHolder.clearContext();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", "en-US,en;q=0.9");

        // 2.Act
        final Locale resolved = resolver.resolveLocale(request);

        // 3.Assert
        assertEquals(SupportedLocales.ENGLISH, resolved);
    }

    @Test
    void testResolveLocalePicksTheFirstSupportedLanguageByWeight() {
        // 1.Arrange
        SecurityContextHolder.clearContext();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", "fr, en;q=0.4, es;q=0.8");

        // 2.Act
        final Locale resolved = resolver.resolveLocale(request);

        // 3.Assert
        assertEquals(SupportedLocales.SPANISH, resolved);
    }

    @Test
    void testResolveLocaleHonoursAcceptLanguageOverAuthenticatedUserPreference() {
        // 1.Arrange
        authenticateAs(USER_ID);
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", "en");

        // 2.Act
        final Locale resolved = resolver.resolveLocale(request);

        // 3.Assert
        assertEquals(SupportedLocales.ENGLISH, resolved);
    }

    @ParameterizedTest
    @ValueSource(strings = {"fr-FR,fr;q=0.9", "en;q=abc"})
    void testResolveLocaleIgnoresUnsupportedAndMalformedAcceptLanguage(final String acceptLanguage) {
        // 1.Arrange
        SecurityContextHolder.clearContext();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", acceptLanguage);

        // 2.Act
        final Locale resolved = resolver.resolveLocale(request);

        // 3.Assert
        assertEquals(SupportedLocales.SPANISH, resolved);
    }

    @Test
    void testResolveLocaleHonoursAuthenticatedUserPreference() {
        // 1.Arrange
        authenticateAs(USER_ID);
        when(userLocaleService.findUserPreferredLocale(USER_ID)).thenReturn(Optional.of(SupportedLocales.ENGLISH));
        final MockHttpServletRequest request = new MockHttpServletRequest();

        // 2.Act
        final Locale resolved = resolver.resolveLocale(request);

        // 3.Assert
        assertEquals(SupportedLocales.ENGLISH, resolved);
    }

    @Test
    void testResolveLocaleIsSpanishWhenAuthenticatedUserHasNoStoredPreference() {
        // 1.Arrange
        authenticateAs(USER_ID);
        when(userLocaleService.findUserPreferredLocale(USER_ID)).thenReturn(Optional.empty());
        final MockHttpServletRequest request = new MockHttpServletRequest();

        // 2.Act
        final Locale resolved = resolver.resolveLocale(request);

        // 3.Assert
        assertEquals(SupportedLocales.SPANISH, resolved);
    }

    private static void authenticateAs(final long userId) {
        final RydenUserDetails principal = RydenUserDetails.builder()
                .passwordVersion(0)
                .userId(userId)
                .email("test@example.com")
                .forename("Test")
                .surname("User")
                .encodedPassword("x")
                .authorities(Collections.singletonList(new SimpleGrantedAuthority("ROLE_USER")))
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, "x", principal.getAuthorities()));
    }
}
