package ar.edu.itba.paw.webapp.security.jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import javax.servlet.FilterChain;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.properties.AppSecurityJwtProperties;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.config.JacksonConfig;
import ar.edu.itba.paw.webapp.security.SecurityErrorWriter;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    private static final Locale SPANISH = Locale.forLanguageTag("es");
    private static final String SECRET = "unit-test-secret-value-please-change-me-long-enough";

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private UserService userService;

    private JwtTokenService tokenService;
    private JwtAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        final AppSecurityJwtProperties props = new AppSecurityJwtProperties(SECRET, "ryden", 15, 30);
        tokenService = new JwtTokenService(props, testEnvironment(), Clock.systemUTC());
        final StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage(MessageKeys.AUTH_TOKEN_INVALID, SPANISH, "Tu sesión ya no es válida.");
        messages.addMessage(MessageKeys.AUTH_CREDENTIALS_INVALID, SPANISH, "Credenciales inválidas.");
        messages.addMessage(MessageKeys.ERROR_UNEXPECTED, SPANISH, "Ocurrió un error inesperado.");
        filter = new JwtAuthenticationFilter(authenticationManager, tokenService, userService,
                new SecurityErrorWriter(new JacksonConfig().objectMapper(), new LocaleMessages(messages)));
        SecurityContextHolder.clearContext();
    }

    /**
     * State-based fake: records the {@link Authentication} visible to downstream servlets while
     * the chain runs (the filter clears the context afterwards). That downstream view IS the
     * filter's contract, so tests assert on the captured object itself.
     */
    private static final class CapturingFilterChain implements FilterChain {

        private boolean reached;
        private Authentication authentication;

        @Override
        public void doFilter(final ServletRequest request, final ServletResponse response) {
            reached = true;
            authentication = SecurityContextHolder.getContext().getAuthentication();
        }

        boolean reached() {
            return reached;
        }

        Authentication capturedAuthentication() {
            return authentication;
        }
    }

    @Test
    void testExpiredAccessIsATokenExpired401() throws Exception {
        // 1.Arrange — same key, negative lifetime: the token is expired as soon as it is issued
        final JwtTokenService expiringService = new JwtTokenService(
                new AppSecurityJwtProperties(SECRET, "ryden", -1, -1), testEnvironment(), Clock.systemUTC());
        final String access = issue(expiringService, 0).getHeader(JwtTokenService.ACCESS_TOKEN_HEADER);

        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(bearerRequest(access), response, chain);

        // 3.Assert — rejected before the (public) endpoint runs
        assertRejected(response, chain, "token_expired");
    }

    @Test
    void testMalformedBearerIsAnInvalidToken401() throws Exception {
        // 1.Arrange
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(bearerRequest("not-a-jwt"), response, chain);

        // 3.Assert
        assertRejected(response, chain, "invalid_token");
    }

    @Test
    void testBearerSchemeWithoutTokenIsAnInvalidToken401() throws Exception {
        // 1.Arrange
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/webapp/api/cars");
        request.addHeader("Authorization", "Bearer");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertRejected(response, chain, "invalid_token");
    }

    @Test
    void testLowercaseBearerSchemeAuthenticates() throws Exception {
        // 1.Arrange — RFC 7235 §2.1: the scheme is case-insensitive
        final String access = issueAccess(4);
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(dbUser(true, 4)));
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/webapp/api/cars");
        request.addHeader("Authorization", "bearer " + access);
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, new MockHttpServletResponse(), chain);

        // 3.Assert
        assertNotNull(chain.capturedAuthentication());
        assertEquals(42L, ((RydenUserDetails) chain.capturedAuthentication().getPrincipal()).getUserId());
    }

    @Test
    void testInvalidTokenMessageFollowsTheRequestLanguage() throws Exception {
        // 1.Arrange — RydenLocaleFilter sets the request's locale before this filter runs
        LocaleContextHolder.setLocale(SPANISH);
        final MockHttpServletResponse response = new MockHttpServletResponse();

        // 2.Act
        try {
            filter.doFilter(bearerRequest("not-a-jwt"), response, new CapturingFilterChain());
        } finally {
            LocaleContextHolder.resetLocaleContext();
        }

        // 3.Assert
        assertTrue(response.getContentAsString().contains("Tu sesión ya no es válida."));
    }

    @Test
    void testRequestWithoutAuthorizationContinuesAnonymously() throws Exception {
        // 1.Arrange
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/webapp/api/cars");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertTrue(chain.reached());
        assertNull(chain.capturedAuthentication());
    }

    @Test
    void testRefreshRejectedWhenPasswordVersionMismatch() throws Exception {
        // 1.Arrange — token issued at version 0; DB now at 1 after password change
        final String refresh = issueRefresh(0);
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(dbUser(true, 1)));

        final MockHttpServletRequest request = bearerRequest(refresh);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert — no rotation
        assertNull(response.getHeader(JwtTokenService.ACCESS_TOKEN_HEADER));
        assertRejected(response, chain, "invalid_token");
    }

    @Test
    void testRefreshRejectedWhenEmailNotValidated() throws Exception {
        // 1.Arrange
        final String refresh = issueRefresh(0);
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(dbUser(false, 0)));

        final MockHttpServletRequest request = bearerRequest(refresh);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertNull(response.getHeader(JwtTokenService.ACCESS_TOKEN_HEADER));
        assertRejected(response, chain, "invalid_token");
    }

    @Test
    void testRefreshRotatesWhenCredentialsEpochMatches() throws Exception {
        // 1.Arrange
        final String refresh = issueRefresh(2);
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(dbUser(true, 2)));

        final MockHttpServletRequest request = bearerRequest(refresh);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert — downstream saw the reloaded principal; token pair rotated
        final Authentication authentication = chain.capturedAuthentication();
        assertNotNull(authentication);
        assertTrue(authentication.isAuthenticated());
        assertEquals(42L, ((RydenUserDetails) authentication.getPrincipal()).getUserId());
        assertNotNull(response.getHeader(JwtTokenService.ACCESS_TOKEN_HEADER));
        assertNotNull(response.getHeader(JwtTokenService.REFRESH_TOKEN_HEADER));
        final TokenService.ParsedJwt rotated =
                tokenService.parseToken(response.getHeader(JwtTokenService.REFRESH_TOKEN_HEADER));
        assertNotNull(rotated);
        assertEquals(2, rotated.passwordVersion());
    }

    @Test
    void testBearerGrantsTheRoleOfTheStoredAccount() throws Exception {
        // 1.Arrange
        final User admin = User.builder()
                .id(42L)
                .email("ana@example.com")
                .forename("Ana")
                .surname("Beltran")
                .emailValidated(true)
                .passwordVersion(2)
                .userRole(UserRole.ADMIN)
                .build();
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(admin));
        final MockHttpServletRequest request = bearerRequest(issueAccess(2));
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, new MockHttpServletResponse(), chain);

        // 3.Assert
        assertEquals(
                List.of("ROLE_ADMIN"),
                chain.capturedAuthentication().getAuthorities().stream().map(GrantedAuthority::getAuthority).toList());
    }

    @Test
    void testAccessRejectedWhenPasswordVersionMismatch() throws Exception {
        // 1.Arrange
        final String access = issueAccess(0);
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(dbUser(true, 1)));

        final MockHttpServletRequest request = bearerRequest(access);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertRejected(response, chain, "invalid_token");
    }

    @Test
    void testAccessAcceptedWhenCredentialsEpochMatches() throws Exception {
        // 1.Arrange
        final String access = issueAccess(4);
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(dbUser(true, 4)));

        final MockHttpServletRequest request = bearerRequest(access);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert — downstream saw an authenticated principal for the token's user
        final Authentication authentication = chain.capturedAuthentication();
        assertNotNull(authentication);
        assertTrue(authentication.isAuthenticated());
        assertEquals(42L, ((RydenUserDetails) authentication.getPrincipal()).getUserId());
    }

    @Test
    void testAccessRejectedForADeletedAccount() throws Exception {
        // 1.Arrange — the token matches the DB epoch, so only the deletion can reject it.
        final User deleted = deletedDbUser();
        final String access = issueAccess(deleted.getPasswordVersion());
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(deleted));

        final MockHttpServletRequest request = bearerRequest(access);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertRejected(response, chain, "invalid_token");
    }

    @Test
    void testRefreshRejectedForADeletedAccount() throws Exception {
        // 1.Arrange — the token matches the DB epoch, so only the deletion can reject it.
        final User deleted = deletedDbUser();
        final String refresh = issueRefresh(deleted.getPasswordVersion());
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(deleted));

        final MockHttpServletRequest request = bearerRequest(refresh);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert — no rotation
        assertNull(response.getHeader(JwtTokenService.ACCESS_TOKEN_HEADER));
        assertRejected(response, chain, "invalid_token");
    }

    @ParameterizedTest
    @ValueSource(strings = {"x\0@example.com:x", "x\n@example.com:x", "user@example.com:pass\0word"})
    void testBasicCredentialsWithControlCharactersAreRejectedBeforeAuthenticating(final String credentials)
            throws Exception {
        // 1.Arrange
        final MockHttpServletRequest request = basicRequest(credentials);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertFalse(chain.reached());
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals(BearerChallenge.DEFAULT, response.getHeader(HttpHeaders.WWW_AUTHENTICATE));
        assertTrue(response.getContentAsString().contains("\"code\":\"invalid_credentials\""));
        Mockito.verifyNoInteractions(authenticationManager);
    }

    @Test
    void testUnexpectedFailureDuringBasicAuthenticationAnswersApiInternalError() throws Exception {
        // 1.Arrange
        Mockito.when(authenticationManager.authenticate(ArgumentMatchers.any()))
                .thenThrow(new RuntimeException("secret-db-detail"));
        final MockHttpServletRequest request = basicRequest("ana@example.com:secret");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertFalse(chain.reached());
        assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, response.getStatus());
        assertTrue(response.getContentType().startsWith(VndMediaType.ERROR_V1_JSON));
        assertEquals(HttpHeaders.ACCEPT_LANGUAGE, response.getHeader(HttpHeaders.VARY));
        assertTrue(response.getContentAsString().contains("\"code\":\"error.unexpected\""));
        assertFalse(response.getContentAsString().contains("secret-db-detail"));
    }

    @Test
    void testUnexpectedFailureDuringBearerAuthenticationAnswersApiInternalError() throws Exception {
        // 1.Arrange
        final String access = issueAccess(1);
        Mockito.when(userService.getUserById(42L)).thenThrow(new RuntimeException("secret-db-detail"));
        final MockHttpServletRequest request = bearerRequest(access);
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertFalse(chain.reached());
        assertEquals(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, response.getStatus());
        assertTrue(response.getContentType().startsWith(VndMediaType.ERROR_V1_JSON));
        assertEquals(HttpHeaders.ACCEPT_LANGUAGE, response.getHeader(HttpHeaders.VARY));
        assertTrue(response.getContentAsString().contains("\"code\":\"error.unexpected\""));
        assertFalse(response.getContentAsString().contains("secret-db-detail"));
    }

    @Test
    void testUnexpectedFailureLeavesCommittedResponseUntouched() throws Exception {
        // 1.Arrange
        Mockito.when(authenticationManager.authenticate(ArgumentMatchers.any()))
                .thenThrow(new RuntimeException("boom"));
        final MockHttpServletRequest request = basicRequest("ana@example.com:secret");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        response.flushBuffer();
        final CapturingFilterChain chain = new CapturingFilterChain();

        // 2.Act
        filter.doFilter(request, response, chain);

        // 3.Assert
        assertFalse(chain.reached());
        assertEquals("", response.getContentAsString());
    }

    private static MockHttpServletRequest basicRequest(final String credentials) {
        final String encoded = Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/webapp/api/cars");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Basic " + encoded);
        return request;
    }

    /** A deleted account whose email was verified: {@code anonymize} moves its epoch from 3 to 4. */
    private static User deletedDbUser() {
        final User user = dbUser(true, 3);
        user.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC),
                "unusable-hash");
        return user;
    }

    private static User dbUser(final boolean emailValidated, final int passwordVersion) {
        return User.builder()
                .id(42L)
                .email("ana@example.com")
                .forename("Ana")
                .surname("Beltran")
                .emailValidated(emailValidated)
                .passwordVersion(passwordVersion)
                .userRole(UserRole.USER)
                .memberSince(LocalDate.of(2024, 1, 1))
                .build();
    }

    /** A 401 with the RFC 6750 challenge and the given code, written before the endpoint runs. */
    private static void assertRejected(final MockHttpServletResponse response,
                                       final CapturingFilterChain chain,
                                       final String code) throws Exception {
        assertFalse(chain.reached());
        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals(BearerChallenge.INVALID_TOKEN, response.getHeader("WWW-Authenticate"));
        assertTrue(response.getContentAsString().contains("\"code\":\"" + code + "\""));
    }

    private String issueRefresh(final int passwordVersion) {
        return issue(tokenService, passwordVersion).getHeader(JwtTokenService.REFRESH_TOKEN_HEADER);
    }

    private String issueAccess(final int passwordVersion) {
        return issue(tokenService, passwordVersion).getHeader(JwtTokenService.ACCESS_TOKEN_HEADER);
    }

    private static MockHttpServletResponse issue(final JwtTokenService service, final int passwordVersion) {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/webapp");
        service.attachTokenHeaders(response, principal(passwordVersion), request);
        return response;
    }

    private static MockEnvironment testEnvironment() {
        final MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        return environment;
    }

    private static RydenUserDetails principal(final int passwordVersion) {
        final Set<GrantedAuthority> authorities = Set.of(new SimpleGrantedAuthority("ROLE_USER"));
        return RydenUserDetails.builder()
                .userId(42L)
                .email("ana@example.com")
                .encodedPassword("hash")
                .authorities(authorities)
                .passwordVersion(passwordVersion)
                .build();
    }

    private static MockHttpServletRequest bearerRequest(final String token) {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/webapp/api/cars");
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }
}
