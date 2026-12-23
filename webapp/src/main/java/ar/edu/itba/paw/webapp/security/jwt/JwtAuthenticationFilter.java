package ar.edu.itba.paw.webapp.security.jwt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Optional;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.codec.Base64;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.security.SecurityErrorWriter;
import ar.edu.itba.paw.webapp.security.auth.RydenAuthorities;
import ar.edu.itba.paw.webapp.security.auth.exception.LoginRateLimitedAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.OtpRateLimitedAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.PasswordResetRequiredAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.security.auth.userdetails.UserRoleAuthorities;

/**
 * Resolves authentication from {@code Authorization: Basic} (login) or {@code Bearer} (access/refresh).
 * A refresh token authenticates the request and rotates the token pair into response headers.
 * Refresh always reloads the user and roles from the database so revoked accounts, role changes,
 * password changes (credentials epoch), and unverified emails take effect on the next rotation
 * (JWT claims alone are not authoritative for refresh). Normal access tokens also reload roles from
 * the database on each request (same credentials-epoch / email-validation gates) so admin demotions
 * apply immediately. A mailed code (password reset or email verification) never gets a token.
 * A Bearer token that fails any of these checks answers 401 ({@code token_expired} or {@code invalid_token})
 * with {@link BearerChallenge#INVALID_TOKEN}, on public endpoints too.
 */
public final class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger LOGGER = LoggerFactory.getLogger(JwtAuthenticationFilter.class);

    private static final String BASIC_SCHEME = "Basic";
    private static final String BEARER_SCHEME = "Bearer";

    /**
     * {@code PATCH /api/users/{id}}, the only business operation allowed under a mailed code. Matched on the path
     * within the application, so the context path does not matter, with the pattern {@code WebAuthConfig} uses.
     */
    private static final RequestMatcher USER_PATCH =
            new AntPathRequestMatcher("/api/users/*", HttpMethod.PATCH.name(), true, new UrlPathHelper());

    private final AuthenticationManager authenticationManager;
    private final TokenService tokenService;
    private final UserService userService;
    private final SecurityErrorWriter errorWriter;

    public JwtAuthenticationFilter(final AuthenticationManager authenticationManager,
                                   final TokenService tokenService,
                                   final UserService userService,
                                   final SecurityErrorWriter errorWriter) {
        this.authenticationManager = authenticationManager;
        this.tokenService = tokenService;
        this.userService = userService;
        this.errorWriter = errorWriter;
    }

    @Override
    protected void doFilterInternal(final HttpServletRequest request,
                                    final HttpServletResponse response,
                                    final FilterChain filterChain) throws ServletException, IOException {
        final String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        try {
            if (StringUtils.hasText(header)) {
                // RFC 7235 §2.1: the scheme is case-insensitive; a scheme without credentials is invalid.
                final String trimmed = header.trim();
                final int space = trimmed.indexOf(' ');
                final String scheme = space < 0 ? trimmed : trimmed.substring(0, space);
                final String credentials = space < 0 ? "" : trimmed.substring(space + 1).trim();
                try {
                    if (BASIC_SCHEME.equalsIgnoreCase(scheme)) {
                        if (!handleBasic(request, response, credentials)) {
                            return;
                        }
                    } else if (BEARER_SCHEME.equalsIgnoreCase(scheme)) {
                        if (!handleBearer(request, response, credentials)) {
                            return;
                        }
                    }
                } catch (final RuntimeException ex) {
                    SecurityContextHolder.clearContext();
                    LOGGER.atError().setCause(ex).log("Unexpected failure while authenticating request");
                    if (!response.isCommitted()) {
                        errorWriter.internalServerError(
                                response, MessageKeys.ERROR_UNEXPECTED, MessageKeys.ERROR_UNEXPECTED);
                    }
                    return;
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** @return {@code true} to continue the chain; {@code false} if an error body was already written. */
    private boolean handleBasic(final HttpServletRequest request,
                                final HttpServletResponse response,
                                final String credentialsBase64) throws IOException {
        final String credentials;
        try {
            final byte[] decoded = Base64.decode(credentialsBase64.getBytes(StandardCharsets.UTF_8));
            credentials = new String(decoded, StandardCharsets.UTF_8);
        } catch (final IllegalArgumentException ex) {
            writeUnauthorized(response, "invalid_credentials",
                    MessageKeys.AUTH_CREDENTIALS_INVALID);
            return false;
        }
        final int colon = credentials.indexOf(':');
        if (colon < 0) {
            writeUnauthorized(response, "invalid_credentials",
                    MessageKeys.AUTH_CREDENTIALS_INVALID);
            return false;
        }
        final String email = credentials.substring(0, colon);
        final String password = credentials.substring(colon + 1);
        if (containsControlCharacter(email) || password.indexOf('\0') >= 0) {
            writeUnauthorized(response, "invalid_credentials",
                    MessageKeys.AUTH_CREDENTIALS_INVALID);
            return false;
        }
        try {
            final Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, password));
            applyAuthentication(auth, request);
            if (auth.getPrincipal() instanceof RydenUserDetails principal) {
                // A mailed code (reset or verification): the user URN via Link only, no JWT grant.
                // The SPA uses the code with the same Basic on PATCH /users/{id}.
                if (hasAccountCode(principal)) {
                    tokenService.attachAuthenticatedUserLink(response, principal, request);
                } else {
                    tokenService.attachTokenHeaders(response, principal, request);
                }
                // The code's probe may hit GET / (permitAll) to discover authenticated-user.
                // Do not leave a code principal authenticated for business routes.
                if (hasAccountCode(principal) && !USER_PATCH.matches(request)) {
                    SecurityContextHolder.clearContext();
                }
            }
            return true;
        } catch (final PasswordResetRequiredAuthenticationException ex) {
            writeUnauthorized(response, "password_reset_required",
                    MessageKeys.AUTH_PASSWORD_RESET_REQUIRED);
            return false;
        } catch (final LoginRateLimitedAuthenticationException ex) {
            writeTooManyAttempts(
                    response, "login_rate_limited", MessageKeys.AUTH_LOGIN_RATE_LIMITED, ex.getRetryAfterSeconds());
            return false;
        } catch (final OtpRateLimitedAuthenticationException ex) {
            writeTooManyAttempts(
                    response, "otp_rate_limited", MessageKeys.USER_OTP_ATTEMPTS_EXCEEDED, ex.getRetryAfterSeconds());
            return false;
        } catch (final AuthenticationException ex) {
            writeUnauthorized(response, "invalid_credentials",
                    MessageKeys.AUTH_CREDENTIALS_INVALID);
            return false;
        }
    }

    /**
     * A Bearer token that cannot authenticate the request is a 401, even on a public endpoint: going on
     * as anonymous would hide from the client that its session is gone.
     *
     * @return {@code true} to continue the chain; {@code false} if an error body was already written.
     */
    private boolean handleBearer(final HttpServletRequest request,
                                 final HttpServletResponse response,
                                 final String token) throws IOException {
        final TokenService.ParsedJwt parsed;
        try {
            parsed = tokenService.parseToken(token);
        } catch (final CredentialsExpiredException ex) {
            writeInvalidToken(response, "token_expired", MessageKeys.AUTH_TOKEN_EXPIRED);
            return false;
        } catch (final AuthenticationException ex) {
            writeInvalidToken(response, "invalid_token", MessageKeys.AUTH_TOKEN_INVALID);
            return false;
        }

        final Optional<RydenUserDetails> principal = currentPrincipal(parsed);
        if (principal.isEmpty()) {
            writeInvalidToken(response, "invalid_token", MessageKeys.AUTH_TOKEN_INVALID);
            return false;
        }

        final UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                principal.get(), null, principal.get().getAuthorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        applyAuthentication(authentication, request);

        if (parsed.type().isRefresh()) {
            tokenService.attachTokenHeaders(response, principal.get(), request);
        }
        return true;
    }

    /** The principal a well-signed token stands for today, or empty when the token no longer holds. */
    private Optional<RydenUserDetails> currentPrincipal(final TokenService.ParsedJwt parsed) {
        // Refresh and access both reload roles from the DB, so demotions apply without waiting for the TTL.
        // A mailed code never gets a token, so the roles a token names are never needed here.
        return reloadPrincipalFromDatabase(parsed.userId(), parsed.passwordVersion());
    }

    private static boolean containsControlCharacter(final String value) {
        return value.chars().anyMatch(Character::isISOControl);
    }

    private static boolean hasAccountCode(final RydenUserDetails principal) {
        return principal.getAuthorities().stream()
                .anyMatch(a -> RydenAuthorities.PASSWORD_RESET_OTP.equals(a.getAuthority())
                        || RydenAuthorities.EMAIL_VERIFICATION_OTP.equals(a.getAuthority()));
    }

    /**
     * Rebuilds the security principal from current DB state. Missing or deleted users, unverified emails,
     * and tokens whose {@code passwordVersion} claim does not match the DB epoch do not authenticate
     * and do not rotate tokens. Blocked users remain eligible, as at login: they may have a trip to finish, and an
     * owner blocked for overdue refunds has to sign in to upload the receipts that lift the block.
     */
    private Optional<RydenUserDetails> reloadPrincipalFromDatabase(final long userId,
                                                                   final int tokenPasswordVersion) {
        final Optional<User> userOpt = userService.getUserById(userId);
        if (userOpt.isEmpty()) {
            return Optional.empty();
        }
        final User user = userOpt.get();
        if (user.isDeleted()) {
            return Optional.empty();
        }
        if (!user.isEmailValidated()) {
            return Optional.empty();
        }
        if (user.getPasswordVersion() != tokenPasswordVersion) {
            return Optional.empty();
        }
        return Optional.of(RydenUserDetails.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .authorities(new ArrayList<>(UserRoleAuthorities.fromUserRole(user.getUserRole())))
                .passwordVersion(user.getPasswordVersion())
                .build());
    }

    private static void applyAuthentication(final Authentication authentication,
                                            final HttpServletRequest request) {
        final SecurityContext context = SecurityContextHolder.createEmptyContext();
        if (authentication instanceof UsernamePasswordAuthenticationToken usernamePassword
                && usernamePassword.getDetails() == null) {
            usernamePassword.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        }
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }

    private void writeTooManyAttempts(final HttpServletResponse response, final String code,
                                      final String messageKey, final long retryAfterSeconds) throws IOException {
        errorWriter.tooManyRequests(response, code, messageKey, retryAfterSeconds);
    }

    private void writeInvalidToken(final HttpServletResponse response,
                                   final String code, final String messageKey) throws IOException {
        errorWriter.unauthorized(response, BearerChallenge.INVALID_TOKEN, code, messageKey);
    }

    private void writeUnauthorized(final HttpServletResponse response,
                                   final String code, final String messageKey) throws IOException {
        errorWriter.unauthorized(response, BearerChallenge.DEFAULT, code, messageKey);
    }
}
