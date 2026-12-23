package ar.edu.itba.paw.webapp.security.auth.userdetails;

import java.util.Set;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import ar.edu.itba.paw.models.security.UserRole;

/**
 * Maps a {@link UserRole} to Spring {@link GrantedAuthority} instances. Single place to adjust
 * when {@link UserRole} grows or authority naming changes.
 */
public final class UserRoleAuthorities {

    private UserRoleAuthorities() {
    }

    /** The authorities of an account with {@code role}; a {@link Set}, as Spring authorities have set semantics. */
    public static Set<GrantedAuthority> fromUserRole(final UserRole role) {
        return Set.of(new SimpleGrantedAuthority(role.springAuthorityName()));
    }
}
