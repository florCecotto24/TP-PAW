package ar.edu.itba.paw.webapp.security.jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.servlet.FilterChain;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.config.properties.AppSecurityJwtProperties;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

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
        final MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        tokenService = new JwtTokenService(props, environment);
        filter = new JwtAuthenticationFilter(authenticationManager, tokenService, userService);
        SecurityContextHolder.clearContext();
    }

    /**
     * State-based fake: records the {@link Authentication} visible to downstream servlets while
     * the chain runs (the filter clears the context afterwards). That downstream view IS the
     * filter's contract, so tests assert on the captured object itself.
     */
    private static final class CapturingFilterChain implements FilterChain {

        private Authentication authentication;

        @Override
        public void doFilter(final ServletRequest request, final ServletResponse response) {
            authentication = SecurityContextHolder.getContext().getAuthentication();
        }

        Authentication capturedAuthentication() {
            return authentication;
        }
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

        // 3.Assert — no rotation; request continues unauthenticated
        assertNull(response.getHeader(JwtTokenService.ACCESS_TOKEN_HEADER));
        assertNull(response.getHeader(JwtTokenService.REFRESH_TOKEN_HEADER));
        assertNull(chain.capturedAuthentication());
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
        assertNull(chain.capturedAuthentication());
    }

    @Test
    void testRefreshRotatesWhenCredentialsEpochMatches() throws Exception {
        // 1.Arrange
        final String refresh = issueRefresh(2);
        Mockito.when(userService.getUserById(42L)).thenReturn(Optional.of(dbUser(true, 2)));
        Mockito.when(userService.findRolesForUser(42L)).thenReturn(List.of(UserRole.USER));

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
        assertEquals(2, rotated.principal().getPasswordVersion());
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
        assertNull(chain.capturedAuthentication());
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
        assertNull(chain.capturedAuthentication());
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

        // 3.Assert — no rotation; request continues unauthenticated
        assertNull(response.getHeader(JwtTokenService.ACCESS_TOKEN_HEADER));
        assertNull(chain.capturedAuthentication());
    }

    /** A deleted account whose email was verified: {@code anonymize} moves its epoch from 3 to 4. */
    private static User deletedDbUser() {
        final User user = dbUser(true, 3);
        user.anonymize(java.time.OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, java.time.ZoneOffset.UTC),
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
                .memberSince(java.time.LocalDate.of(2024, 1, 1))
                .build();
    }

    private String issueRefresh(final int passwordVersion) {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/webapp");
        tokenService.attachTokenHeaders(response, principal(passwordVersion), request);
        return response.getHeader(JwtTokenService.REFRESH_TOKEN_HEADER);
    }

    private String issueAccess(final int passwordVersion) {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/webapp");
        tokenService.attachTokenHeaders(response, principal(passwordVersion), request);
        return response.getHeader(JwtTokenService.ACCESS_TOKEN_HEADER);
    }

    private static RydenUserDetails principal(final int passwordVersion) {
        final Set<GrantedAuthority> authorities = Set.of(new SimpleGrantedAuthority("ROLE_USER"));
        return RydenUserDetails.builder()
                .userId(42L)
                .email("ana@example.com")
                .forename("Ana")
                .surname("Beltran")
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
