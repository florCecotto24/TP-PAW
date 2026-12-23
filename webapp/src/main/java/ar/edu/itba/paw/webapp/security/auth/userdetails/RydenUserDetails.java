package ar.edu.itba.paw.webapp.security.auth.userdetails;

import java.util.Collection;
import java.util.Objects;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** {@link UserDetails} view of a domain user (id, email, encoded password, authorities). */
public final class RydenUserDetails implements UserDetails {

    private final long userId;
    private final String email;
    private final String encodedPassword;
    private final Collection<? extends GrantedAuthority> authorities;
    private final int passwordVersion;

    private RydenUserDetails(
            final long userId,
            final String email,
            final String encodedPassword,
            final Collection<? extends GrantedAuthority> authorities,
            final int passwordVersion) {
        this.userId = userId;
        this.email = email;
        this.encodedPassword = encodedPassword;
        this.authorities = authorities;
        this.passwordVersion = passwordVersion;
    }

    /** The only way to create one: email and authorities are required, the rest may stay unset. */
    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private long userId;
        private String email;
        private String encodedPassword;
        private Collection<? extends GrantedAuthority> authorities;
        private int passwordVersion;

        public Builder userId(final long userId) {
            this.userId = userId;
            return this;
        }

        public Builder email(final String email) {
            this.email = email;
            return this;
        }

        public Builder encodedPassword(final String encodedPassword) {
            this.encodedPassword = encodedPassword;
            return this;
        }

        public Builder authorities(final Collection<? extends GrantedAuthority> authorities) {
            this.authorities = authorities;
            return this;
        }

        public Builder passwordVersion(final int passwordVersion) {
            this.passwordVersion = passwordVersion;
            return this;
        }

        public RydenUserDetails build() {
            Objects.requireNonNull(email, "email");
            Objects.requireNonNull(authorities, "authorities");
            return new RydenUserDetails(userId, email, encodedPassword, authorities, passwordVersion);
        }
    }

    public long getUserId() {
        return userId;
    }

    public int getPasswordVersion() {
        return passwordVersion;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return encodedPassword;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
