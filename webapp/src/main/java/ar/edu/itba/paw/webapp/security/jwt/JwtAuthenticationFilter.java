package ar.edu.itba.paw.webapp.security.jwt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.codec.Base64;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.security.auth.RydenAuthorities;
import ar.edu.itba.paw.webapp.security.auth.exception.InvalidVerificationCodeAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.LoginRateLimitedAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.OtpRateLimitedAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.PasswordResetRequiredAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.security.auth.userdetails.UserRoleAuthorities;
import ar.edu.itba.paw.webapp.util.LocaleMessages;

/**
 * Resolves authentication from {@code Authorization: Basic} (login) or {@code Bearer} (access/refresh).
 * A refresh token authenticates the request and rotates the token pair into response headers.
 * Refresh always reloads the user and roles from the database so revoked accounts, role changes,
 * password changes (credentials epoch), and unverified emails take effect on the next rotation
 * (JWT claims alone are not authoritative for refresh). Normal access tokens also reload roles from
 * the database on each request (same credentials-epoch / email-validation gates) so admin demotions
 * apply immediately; password-reset OTP access keeps JWT authorities because that grant is not a DB role.
 * A Bearer token that fails any of these checks answers 401 ({@code token_expired} or {@code invalid_token})
 * with {@link BearerChallenge#INVALID_TOKEN}, on public endpoints too.
 */
public final class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BASIC_SCHEME = "Basic";
    private static final String BEARER_SCHEME = "Bearer";
    private static final ObjectMapper ERROR_MAPPER = new ObjectMapper();

    private final AuthenticationManager authenticationManager;
    private final TokenService tokenService;
    private final UserService userService;
    private final LocaleMessages localeMessages;

    public JwtAuthenticationFilter(final AuthenticationManager authenticationManager,
                                   final TokenService tokenService,
                                   final UserService userService,
                                   final LocaleMessages localeMessages) {
        this.authenticationManager = authenticationManager;
        this.tokenService = tokenService;
        this.userService = userService;
        this.localeMessages = localeMessages;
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
                if (BASIC_SCHEME.equalsIgnoreCase(scheme)) {
                    if (!handleBasic(request, response, credentials)) {
                        return;
                    }
                } else if (BEARER_SCHEME.equalsIgnoreCase(scheme)) {
                    if (!handleBearer(request, response, credentials)) {
                        return;
                    }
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
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "invalid_credentials",
                    MessageKeys.AUTH_CREDENTIALS_INVALID);
            return false;
        }
        final int colon = credentials.indexOf(':');
        if (colon < 0) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "invalid_credentials",
                    MessageKeys.AUTH_CREDENTIALS_INVALID);
            return false;
        }
        final String email = credentials.substring(0, colon);
        final String password = credentials.substring(colon + 1);
        try {
            final Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, password));
            applyAuthentication(auth, request);
            if (auth.getPrincipal() instanceof RydenUserDetails principal) {
                // Password-reset OTP: discover user URN via Link only — no JWT grant.
                // The SPA completes the reset with the same Basic on PATCH /users/{id}.
                if (hasPasswordResetOtp(principal)) {
                    tokenService.attachAuthenticatedUserLink(response, principal, request);
                } else {
                    tokenService.attachTokenHeaders(response, principal, request);
                }
                // OTP Basic probe may hit GET / (permitAll) to discover authenticated-user.
                // Do not leave a password-reset principal authenticated for business routes.
                if (hasPasswordResetOtp(principal) && !isUserPasswordPatch(request)) {
                    SecurityContextHolder.clearContext();
                }
            }
            return true;
        } catch (final PasswordResetRequiredAuthenticationException ex) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "password_reset_required",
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
        } catch (final InvalidVerificationCodeAuthenticationException ex) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, MessageKeys.USER_VERIFICATION_CODE_INVALID,
                    MessageKeys.USER_VERIFICATION_CODE_INVALID);
            return false;
        } catch (final AuthenticationException ex) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "invalid_credentials",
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

        final Optional<RydenUserDetails> principal = currentPrincipal(parsed, request);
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
    private Optional<RydenUserDetails> currentPrincipal(final TokenService.ParsedJwt parsed,
                                                        final HttpServletRequest request) {
        final RydenUserDetails claims = parsed.principal();
        if (!parsed.type().isRefresh() && hasPasswordResetOtp(claims)) {
            // OTP grant is not a DB role — keep JWT authorities; only gate credentials + route.
            return credentialsStillValid(claims.getUserId(), claims.getPasswordVersion())
                    && isUserPasswordPatch(request)
                    ? Optional.of(claims)
                    : Optional.empty();
        }
        // Refresh and access both reload roles from the DB, so demotions apply without waiting for the TTL.
        return reloadPrincipalFromDatabase(claims.getUserId(), claims.getPasswordVersion());
    }

    private static boolean hasPasswordResetOtp(final RydenUserDetails principal) {
        return principal.getAuthorities().stream()
                .anyMatch(a -> RydenAuthorities.PASSWORD_RESET_OTP.equals(a.getAuthority()));
    }

    /** {@code PATCH …/api/users/{id}} — the only business operation allowed under OTP grant. */
    private static boolean isUserPasswordPatch(final HttpServletRequest request) {
        if (!"PATCH".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        final String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        // Context path may be /webapp or /paw-2026a-08; match …/api/users/{numericId}
        return uri.matches(".*/api/users/\\d+/?$");
    }

    /**
     * Rebuilds the security principal from current DB state. Missing or deleted users, unverified emails,
     * and tokens whose {@code passwordVersion} claim does not match the DB epoch do not authenticate
     * and do not rotate tokens. Blocked users remain eligible (same policy as login).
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
        if (!Boolean.TRUE.equals(user.getEmailValidated().orElse(false))) {
            return Optional.empty();
        }
        if (user.getPasswordVersion() != tokenPasswordVersion) {
            return Optional.empty();
        }
        return Optional.of(new RydenUserDetails(
                user.getId(),
                user.getEmail(),
                user.getForename(),
                user.getSurname(),
                null,
                new ArrayList<>(UserRoleAuthorities.fromUserRoles(userService.findRolesForUser(user.getId()))),
                user.getRoleAssignedBy().orElse(null),
                user.getPasswordVersion()));
    }

    /**
     * Lightweight gate for access tokens: account not deleted, email still verified and credentials epoch
     * unchanged.
     */
    private boolean credentialsStillValid(final long userId, final int tokenPasswordVersion) {
        final Optional<User> userOpt = userService.getUserById(userId);
        if (userOpt.isEmpty()) {
            return false;
        }
        final User user = userOpt.get();
        if (user.isDeleted()) {
            return false;
        }
        if (!Boolean.TRUE.equals(user.getEmailValidated().orElse(false))) {
            return false;
        }
        return user.getPasswordVersion() == tokenPasswordVersion;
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
        response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        writeError(response, 429, code, messageKey);
    }

    private void writeInvalidToken(final HttpServletResponse response,
                                   final String code, final String messageKey) throws IOException {
        writeError(response, HttpServletResponse.SC_UNAUTHORIZED, BearerChallenge.INVALID_TOKEN, code, messageKey);
    }

    private void writeError(final HttpServletResponse response, final int status,
                            final String code, final String messageKey) throws IOException {
        writeError(response, status, BearerChallenge.DEFAULT, code, messageKey);
    }

    /** The message is resolved in the request's language ({@code RydenLocaleFilter} runs before this one). */
    private void writeError(final HttpServletResponse response, final int status, final String challenge,
                            final String code, final String messageKey) throws IOException {
        response.setStatus(status);
        if (status == HttpServletResponse.SC_UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, challenge);
        }
        response.setContentType(VndMediaType.ERROR_V1_JSON);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        final Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status);
        body.put("code", code);
        body.put("message", localeMessages.msg(messageKey));
        response.getWriter().write(ERROR_MAPPER.writeValueAsString(body));
    }
}
