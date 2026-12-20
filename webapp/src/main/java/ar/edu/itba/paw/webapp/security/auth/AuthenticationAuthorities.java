package ar.edu.itba.paw.webapp.security.auth;

import org.springframework.lang.Nullable;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import ar.edu.itba.paw.models.security.UserRole;

/**
 * Stateless helpers to inspect Spring Security {@link Authentication} objects: whether one is an
 * {@link UserRole#ADMIN} or holds a mailed account code.
 */
public final class AuthenticationAuthorities {

    private static final String ROLE_ADMIN_AUTHORITY = UserRole.ADMIN.springAuthorityName();

    private AuthenticationAuthorities() {
    }

    public static boolean hasPasswordResetOtp(@Nullable final Authentication authentication) {
        return hasAuthority(authentication, RydenAuthorities.PASSWORD_RESET_OTP);
    }

    public static boolean hasEmailVerificationOtp(@Nullable final Authentication authentication) {
        return hasAuthority(authentication, RydenAuthorities.EMAIL_VERIFICATION_OTP);
    }

    public static boolean hasAdminRole(@Nullable final Authentication authentication) {
        return hasAuthority(authentication, ROLE_ADMIN_AUTHORITY);
    }

    private static boolean hasAuthority(@Nullable final Authentication authentication, final String name) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return false;
        }
        for (final GrantedAuthority authority : authentication.getAuthorities()) {
            if (name.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
