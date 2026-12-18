package ar.edu.itba.paw.webapp.security.jwt;

/**
 * {@code WWW-Authenticate} values for 401 responses (RFC 7235 §4.1 requires one on every 401).
 * Only Bearer is advertised: a {@code Basic} challenge makes a browser that reaches a 401 directly
 * open its native credential dialog (see {@code WebAuthConfig#restAuthenticationEntryPoint}).
 */
public final class BearerChallenge {

    /** No credentials, or credentials that are not a token (a wrong code, a wrong password). */
    public static final String DEFAULT = "Bearer realm=\"ryden\"";

    /** A Bearer token that was sent but is expired, malformed or no longer valid (RFC 6750 §3.1). */
    public static final String INVALID_TOKEN = DEFAULT + ", error=\"invalid_token\"";

    private BearerChallenge() {
    }
}
