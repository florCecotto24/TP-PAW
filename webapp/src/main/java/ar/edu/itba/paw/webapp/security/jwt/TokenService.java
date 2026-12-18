package ar.edu.itba.paw.webapp.security.jwt;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Issues and validates stateless JWT access/refresh tokens (LINEAMIENTOS §1.8).
 */
public interface TokenService {

    /**
     * Request attribute set when a response carries freshly issued JWTs, so
     * {@link ar.edu.itba.paw.webapp.config.ApiCacheHeadersFilter} can mark it {@code no-store}
     * (Jersey exposes servlet request attributes as request-context properties).
     */
    String TOKENS_ISSUED_ATTRIBUTE = TokenService.class.getName() + ".TOKENS_ISSUED";

    void attachTokenHeaders(HttpServletResponse response, RydenUserDetails principal, HttpServletRequest request);

    /**
     * Publishes {@code Link: rel=authenticated-user} without issuing JWT credentials.
     * Used for password-reset OTP Basic probes that must discover the user URN only.
     */
    void attachAuthenticatedUserLink(HttpServletResponse response, RydenUserDetails principal, HttpServletRequest request);

    /**
     * Verifies a Bearer token's signature, issuer and expiry.
     *
     * @throws org.springframework.security.authentication.CredentialsExpiredException if it expired
     * @throws org.springframework.security.authentication.BadCredentialsException if it is not a valid
     *         token of this API (malformed, another key, another issuer)
     */
    ParsedJwt parseToken(String token);

    record ParsedJwt(JwtTokenType type, RydenUserDetails principal) {
    }
}
