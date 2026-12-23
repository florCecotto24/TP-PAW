package ar.edu.itba.paw.webapp.security.jwt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

import javax.crypto.SecretKey;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.core.UriBuilder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.stereotype.Service;

import ar.edu.itba.paw.webapp.config.properties.AppSecurityJwtProperties;
import ar.edu.itba.paw.webapp.config.properties.ConfiguredSecret;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.Keys;

/**
 * No token is stored, so renewing a pair does not cancel the previous one, which lasts until it expires. Each token
 * carries the {@code passwordVersion} of its account, so changing the password revokes all of them at once.
 */
@Service
public final class JwtTokenService implements TokenService {

    private static final Logger LOGGER = LoggerFactory.getLogger(JwtTokenService.class);

    private static final String CLAIM_TOKEN_TYPE = "tokenType";
    private static final String CLAIM_PASSWORD_VERSION = "passwordVersion";

    static final String ACCESS_TOKEN_HEADER = "X-Access-Token";
    static final String REFRESH_TOKEN_HEADER = "X-Refresh-Token";
    static final String AUTHENTICATED_USER_REL = "authenticated-user";

    private final AppSecurityJwtProperties properties;
    private final SecretKey signingKey;
    private final Clock clock;

    @Autowired
    public JwtTokenService(
            final AppSecurityJwtProperties properties, final Environment environment, final Clock clock) {
        this.properties = properties;
        this.signingKey = resolveSigningKey(properties.secret(), environment);
        this.clock = clock;
    }

    @Override
    public void attachTokenHeaders(final HttpServletResponse response,
                                   final RydenUserDetails principal,
                                   final HttpServletRequest request) {
        // A mailed code never reaches here: the filter answers it with the user link alone.
        response.setHeader(ACCESS_TOKEN_HEADER, generateToken(
                principal, JwtTokenType.ACCESS, properties.accessTokenMinutes()));
        response.setHeader(REFRESH_TOKEN_HEADER, generateToken(
                principal, JwtTokenType.REFRESH, properties.refreshTokenDays() * 24 * 60));
        request.setAttribute(TOKENS_ISSUED_ATTRIBUTE, Boolean.TRUE);
        final String userUri = buildUserUri(request, principal.getUserId());
        response.addHeader("Link", String.format("<%s>; rel=\"%s\"", userUri, AUTHENTICATED_USER_REL));
    }

    @Override
    public void attachAuthenticatedUserLink(final HttpServletResponse response,
                                            final RydenUserDetails principal,
                                            final HttpServletRequest request) {
        final String userUri = buildUserUri(request, principal.getUserId());
        response.addHeader("Link", String.format("<%s>; rel=\"%s\"", userUri, AUTHENTICATED_USER_REL));
    }

    @Override
    public ParsedJwt parseToken(final String token) {
        try {
            final Jws<Claims> parsed = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(properties.issuer())
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token);
            final Claims claims = parsed.getPayload();
            final JwtTokenType type = JwtTokenType.fromClaim(String.valueOf(claims.get(CLAIM_TOKEN_TYPE)));
            // Missing passwordVersion → 0, matching the DB default.
            final Integer passwordVersion = claims.get(CLAIM_PASSWORD_VERSION, Integer.class);
            // A subject that is not an id is a NumberFormatException: invalid.
            return new ParsedJwt(type, Long.parseLong(claims.getSubject()),
                    passwordVersion != null ? passwordVersion : 0);
        } catch (ExpiredJwtException ex) {
            LOGGER.atDebug().setCause(ex).log("Expired JWT token");
            throw new CredentialsExpiredException("Expired token.", ex);
        } catch (JwtException | IllegalArgumentException ex) {
            // Bad signature, malformed, wrong issuer, or a stored token's alg (HS512) that does not fit
            // the HMAC key size (WeakKeyException).
            LOGGER.atDebug().setCause(ex).log("Rejected JWT token");
            throw new BadCredentialsException("Invalid token.", ex);
        }
    }

    /** The subject is the user id: no email (personal data) and no roles (read from the database) in the token. */
    private String generateToken(final RydenUserDetails principal,
                                 final JwtTokenType type,
                                 final int lifetimeMinutes) {
        final Instant now = clock.instant();
        final Instant expiry = now.plusSeconds((long) lifetimeMinutes * 60L);

        return Jwts.builder()
                .issuer(properties.issuer())
                .subject(Long.toString(principal.getUserId()))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .claim(CLAIM_TOKEN_TYPE, type.getClaimValue())
                .claim(CLAIM_PASSWORD_VERSION, principal.getPasswordVersion())
                // SHA-256-derived key is 256 bits → HS256 (HS512 would throw WeakKeyException).
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Relative user URN for {@code Link: rel=authenticated-user}. Host-relative so reverse proxies
     * / Vite do not bake a wrong absolute origin; clients resolve against the current API base.
     */
    private static String buildUserUri(final HttpServletRequest request, final long userId) {
        final String context = request.getContextPath() == null ? "" : request.getContextPath();
        // Unlike the links of the bodies, which are absolute: the path alone, context path included.
        return UriBuilder.fromPath(context)
                .path("api")
                .path("users")
                .path(Long.toString(userId))
                .build()
                .toString();
    }

    private static SecretKey resolveSigningKey(final String configuredSecret, final Environment environment) {
        return ConfiguredSecret.resolve("app.security.jwt.secret", configuredSecret, environment)
                .map(secret -> Keys.hmacShaKeyFor(sha256(secret)))
                .orElseGet(() -> Jwts.SIG.HS256.key().build());
    }

    private static byte[] sha256(final String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 must be available to derive the JWT signing key", e);
        }
    }
}
