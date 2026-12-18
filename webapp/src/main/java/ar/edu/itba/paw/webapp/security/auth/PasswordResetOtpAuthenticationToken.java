package ar.edu.itba.paw.webapp.security.auth;

import java.util.Objects;

import org.springframework.security.authentication.AbstractAuthenticationToken;

import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Result of {@code Basic email:code} with a valid password-reset code: grants only
 * {@link RydenAuthorities#PASSWORD_RESET_OTP} and keeps the code for {@code PATCH /users/{id}}.
 *
 * <p>The code is not the credentials: {@code ProviderManager} erases credentials after authenticating, and
 * the PATCH still needs the code to consume it with the new password (audit F-01). The token only lives in
 * the request's security context, which {@code JwtAuthenticationFilter} clears when the request ends.
 */
public final class PasswordResetOtpAuthenticationToken extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;

    private final RydenUserDetails principal;
    private final String resetCode;

    public PasswordResetOtpAuthenticationToken(final RydenUserDetails principal, final String resetCode) {
        super(principal.getAuthorities());
        this.principal = principal;
        this.resetCode = resetCode;
        super.setAuthenticated(true);
    }

    public String getResetCode() {
        return resetCode;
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
        return other instanceof PasswordResetOtpAuthenticationToken token
                && super.equals(token)
                && Objects.equals(resetCode, token.resetCode);
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + Objects.hashCode(resetCode);
    }
}
