package ar.edu.itba.paw.webapp.security.auth;

import java.util.Objects;

import org.springframework.security.authentication.AbstractAuthenticationToken;

import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Result of {@code Basic email:code} with a valid mailed code: grants only the authority of that code
 * ({@link RydenAuthorities#PASSWORD_RESET_OTP} or {@link RydenAuthorities#EMAIL_VERIFICATION_OTP}) and keeps the
 * code for {@code PATCH /users/{id}}, which uses it up.
 *
 * <p>The code is not the credentials: {@code ProviderManager} erases credentials after authenticating, and
 * the PATCH still needs the code to consume it. The token only lives in the request's security context,
 * which {@code JwtAuthenticationFilter} clears when the request ends.
 */
public final class AccountCodeAuthenticationToken extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;

    private final RydenUserDetails principal;
    private final String code;

    public AccountCodeAuthenticationToken(final RydenUserDetails principal, final String code) {
        super(principal.getAuthorities());
        this.principal = principal;
        this.code = code;
        super.setAuthenticated(true);
    }

    public String getCode() {
        return code;
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public RydenUserDetails getPrincipal() {
        return principal;
    }

    @Override
    public boolean equals(final Object other) {
        return other instanceof AccountCodeAuthenticationToken token
                && super.equals(token)
                && Objects.equals(code, token.code);
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + Objects.hashCode(code);
    }
}
