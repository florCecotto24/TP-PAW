package ar.edu.itba.paw.webapp.security.auth;

import java.util.ArrayList;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.user.EmailVerificationService;
import ar.edu.itba.paw.services.user.PasswordLoginService;
import ar.edu.itba.paw.services.user.PasswordResetService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.security.auth.exception.LoginRateLimitedAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.OtpRateLimitedAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.exception.PasswordResetRequiredAuthenticationException;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.security.auth.userdetails.UserRoleAuthorities;

/**
 * Email + secret authentication for the REST API:
 *
 * <ul>
 *   <li>Verified account: {@code Basic email:password} (BCrypt).</li>
 *   <li>Email confirmation (OTP): {@code Basic email:otp} of a pending account — an {@link AccountCodeAuthenticationToken} that grants {@link RydenAuthorities#EMAIL_VERIFICATION_OTP}; the code is consumed on {@code PATCH /users/{id}} with {@code emailVerified: true}.</li>
 *   <li>Password reset (OTP): {@code Basic email:otp} — an {@link AccountCodeAuthenticationToken} that grants {@link RydenAuthorities#PASSWORD_RESET_OTP}; the code is consumed on {@code PATCH /users/{id}} with the new password.</li>
 *   <li>Verified account without a password: only the password reset gets in.</li>
 * </ul>
 *
 * An unknown email, an unverified account with a wrong code and a wrong password fail the same way, a
 * {@link BadCredentialsException} after one BCrypt comparison, until the attempts of the account run out: only an
 * account has a limit, so its 429 tells it from an unknown email, as {@code password_reset_required} does for an
 * account without a password.
 */
@Component
public final class RydenAuthenticationProvider implements AuthenticationProvider {

    /**
     * Precomputed BCrypt hash used only to equalize timing when no stored password is compared.
     * Must match the encoder strength used for real password hashes (Spring BCrypt defaults).
     */
    private static final String DUMMY_BCRYPT_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserService userService;
    private final EmailVerificationService emailVerificationService;
    private final PasswordLoginService passwordLoginService;
    private final PasswordResetService passwordResetService;
    private final PasswordEncoder passwordEncoder;

    @Autowired
    public RydenAuthenticationProvider(
            final UserService userService,
            final EmailVerificationService emailVerificationService,
            final PasswordLoginService passwordLoginService,
            final PasswordResetService passwordResetService,
            final PasswordEncoder passwordEncoder) {
        this.userService = userService;
        this.emailVerificationService = emailVerificationService;
        this.passwordLoginService = passwordLoginService;
        this.passwordResetService = passwordResetService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Authentication authenticate(final Authentication authentication) throws AuthenticationException {
        final String email = authentication.getName();
        final String rawSecret = authentication.getCredentials() != null
                ? authentication.getCredentials().toString()
                : "";

        final Optional<User> userOpt = userService.findByEmailForAuthentication(email);
        if (userOpt.isEmpty()) {
            // Dummy matches so unknown emails pay roughly the same BCrypt cost as existing ones.
            passwordEncoder.matches(rawSecret, DUMMY_BCRYPT_HASH);
            throw new BadCredentialsException("Invalid credentials");
        }
        final User user = userOpt.get();

        final boolean emailVerified = user.isEmailValidated();

        if (!emailVerified) {
            // The code check is cheap: pay the BCrypt cost a password comparison would.
            passwordEncoder.matches(rawSecret, DUMMY_BCRYPT_HASH);
            return authenticateWithEmailVerificationOtp(user, email, rawSecret);
        }

        final boolean hasPassword = user.getPasswordHash().filter(h -> !h.isBlank()).isPresent();
        OtpAttemptsExceededException loginLockout = null;
        if (hasPassword) {
            try {
                if (passwordLoginService.matchesPassword(user, rawSecret)) {
                    return buildAuthentication(user, rawSecret, UserRoleAuthorities.fromUserRoles(
                            userService.findRolesForUser(user.getId())));
                }
            } catch (final OtpAttemptsExceededException ex) {
                // Not thrown yet: the secret may be the mailed reset code, which gets in past the login limit.
                loginLockout = ex;
            }
        }

        try {
            if (passwordResetService.matchesResetCode(email, rawSecret)) {
                // OTP grant must not include ROLE_USER/ADMIN — otherwise the probe issues a
                // usable business session. Only PATCH password is allowed (see Jwt filter).
                return new AccountCodeAuthenticationToken(
                        buildPrincipal(user, Set.of(new SimpleGrantedAuthority(RydenAuthorities.PASSWORD_RESET_OTP))),
                        rawSecret);
            }
        } catch (final OtpAttemptsExceededException ex) {
            throw new OtpRateLimitedAuthenticationException(ex);
        }

        if (!hasPassword) {
            throw new PasswordResetRequiredAuthenticationException();
        }
        if (loginLockout != null) {
            throw new LoginRateLimitedAuthenticationException(loginLockout);
        }
        throw new BadCredentialsException("Invalid credentials");
    }

    /**
     * Like the reset code, the verification code grants no business session: it only lets
     * {@code PATCH /users/{id}} with {@code emailVerified: true} use it up, and that PATCH answers the tokens.
     */
    private Authentication authenticateWithEmailVerificationOtp(final User user, final String email, final String otp) {
        final boolean matches;
        try {
            matches = emailVerificationService.matchesVerificationCode(email, otp);
        } catch (final OtpAttemptsExceededException ex) {
            throw new OtpRateLimitedAuthenticationException(ex);
        }
        if (!matches) {
            // A wrong or used code reads as any other wrong credential.
            throw new BadCredentialsException("Invalid credentials");
        }
        return new AccountCodeAuthenticationToken(
                buildPrincipal(user, Set.of(new SimpleGrantedAuthority(RydenAuthorities.EMAIL_VERIFICATION_OTP))),
                otp);
    }

    private Authentication buildAuthentication(
            final User user,
            final String rawSecret,
            final Set<GrantedAuthority> authorities) {
        final RydenUserDetails principal = buildPrincipal(user, authorities);
        return new UsernamePasswordAuthenticationToken(principal, rawSecret, principal.getAuthorities());
    }

    private static RydenUserDetails buildPrincipal(final User user, final Set<GrantedAuthority> authorities) {
        return RydenUserDetails.builder()
                .userId(user.getId())
                .email(user.getEmail())
                .forename(user.getForename())
                .surname(user.getSurname())
                .encodedPassword(user.getPasswordHash().orElse(""))
                .authorities(new ArrayList<>(authorities))
                .roleAssignedBy(user.getRoleAssignedById().orElse(null))
                .passwordVersion(user.getPasswordVersion())
                .build();
    }

    @Override
    public boolean supports(final Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
