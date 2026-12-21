package ar.edu.itba.paw.webapp.support;

import java.time.LocalDate;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.profile.UserPatchCommand;
import ar.edu.itba.paw.services.user.EmailVerificationService;
import ar.edu.itba.paw.services.user.PasswordResetService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.form.user.PasswordResetForm;
import ar.edu.itba.paw.webapp.form.user.ProfilePasswordChangeForm;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.security.auth.AccountCodeAuthenticationToken;
import ar.edu.itba.paw.webapp.security.auth.AuthenticationAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.security.jwt.TokenService;
import ar.edu.itba.paw.webapp.validation.ValidationGroups;

/**
 * Maps {@link UserPatchForm} to {@link UserPatchCommand} and picks one service operation per PATCH: the email
 * verification by its mailed code ({@code emailVerified: true}, which answers a normal session), the password
 * reset by its mailed code, or {@link UserService#patchUser} for a signed-in body (own password, profile and
 * admin fields together), so {@code UserController} only routes the PATCH.
 */
@Component
public final class UserPatchSupport {

    private final UserService userService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final TokenService tokenService;
    private final FormValidationSupport formValidationSupport;
    private final UserRepresentationSupport userRepresentationSupport;

    @Autowired
    public UserPatchSupport(
            final UserService userService,
            final PasswordResetService passwordResetService,
            final EmailVerificationService emailVerificationService,
            final TokenService tokenService,
            final FormValidationSupport formValidationSupport,
            final UserRepresentationSupport userRepresentationSupport) {
        this.userService = userService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.tokenService = tokenService;
        this.formValidationSupport = formValidationSupport;
        this.userRepresentationSupport = userRepresentationSupport;
    }

    public Response apply(
            final long userId,
            final UserPatchForm patch,
            final RydenUserDetails viewer,
            final UriInfo uriInfo,
            final HttpHeaders httpHeaders,
            final HttpServletRequest servletRequest,
            final HttpServletResponse servletResponse) {
        final UserPatchCommand command = toPatchCommand(patch);
        if (isEmailVerificationOtpPatch()) {
            assertEmailVerificationOtpPatchAllowed(patch, command);
            final AccountCodeAuthenticationToken otp = accountCodeOf(userId);
            emailVerificationService.verifyEmailAndConsumeCode(otp.getPrincipal().getUsername(), otp.getCode());
            // Used once, the code gives the normal session a password would (access and refresh tokens).
            tokenService.attachTokenHeaders(servletResponse, otp.getPrincipal(), servletRequest);
        } else if (isPasswordResetOtpPatch()) {
            final User user = userService.getUserById(userId)
                    .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
            assertPasswordResetOtpPatchAllowed(patch, command);
            validatePasswordReset(patch);
            completePasswordReset(user, patch);
        } else {
            if (patch.getEmailVerified() != null) {
                // Verification is the only way to change it, and a session belongs to a verified account.
                throw new AccessDeniedException("The email is verified with the mailed code only.");
            }
            if (patch.getPassword() != null) {
                validatePasswordChange(patch);
            }
            userService.patchUser(userId, command, viewer.getUserId(), viewer.getPasswordVersion());
        }

        final User updated = userService.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        return userRepresentationSupport.buildUserResponse(updated, uriInfo, viewer, httpHeaders);
    }

    public UserPatchCommand toPatchCommand(final UserPatchForm patch) {
        final UserPatchCommand.Builder builder = UserPatchCommand.builder();
        if (patch.getForename() != null) {
            builder.forename(patch.getForename());
        }
        if (patch.getSurname() != null) {
            builder.surname(patch.getSurname());
        }
        if (patch.getPhoneNumber() != null) {
            builder.phoneNumber(patch.getPhoneNumber());
        }
        if (patch.getBirthDate() != null) {
            builder.birthDate(toBirthDate(patch.getBirthDate()));
        }
        if (patch.getAbout() != null) {
            builder.about(patch.getAbout());
        }
        if (patch.getCbu() != null) {
            builder.cbu(patch.getCbu());
        }
        if (patch.getLatestLocale() != null) {
            builder.latestLocale(patch.getLatestLocale());
        }
        if (patch.getRole() != null) {
            builder.role(patch.getRole());
        }
        if (patch.getBlocked() != null) {
            builder.blocked(patch.getBlocked());
        }
        if (patch.getIdentityValidated() != null) {
            builder.identityValidated(patch.getIdentityValidated());
        }
        if (patch.getLicenseValidated() != null) {
            builder.licenseValidated(patch.getLicenseValidated());
        }
        if (patch.getPassword() != null) {
            builder.passwordChange(patch.getCurrentPassword(), patch.getPassword(), patch.getPasswordConfirm());
        }
        return builder.build();
    }

    public boolean isPasswordResetOtpPatch() {
        return AuthenticationAuthorities.hasPasswordResetOtp(SecurityContextHolder.getContext().getAuthentication());
    }

    public boolean isEmailVerificationOtpPatch() {
        return AuthenticationAuthorities.hasEmailVerificationOtp(
                SecurityContextHolder.getContext().getAuthentication());
    }

    /** A verification code can only set {@code emailVerified} to {@code true}, alone. */
    public void assertEmailVerificationOtpPatchAllowed(
            final UserPatchForm patch,
            final UserPatchCommand command) {
        if (!isEmailVerificationOtpPatch()) {
            return;
        }
        if (!Boolean.TRUE.equals(patch.getEmailVerified())
                || command.hasProfileFields()
                || command.hasAdminFields()
                || patch.getPassword() != null
                || patch.getPasswordConfirm() != null
                || patch.getCurrentPassword() != null) {
            throw new AccessDeniedException("A verification code can only verify the email.");
        }
    }

    public void assertPasswordResetOtpPatchAllowed(
            final UserPatchForm patch,
            final UserPatchCommand command) {
        if (!isPasswordResetOtpPatch()) {
            return;
        }
        if (command.hasProfileFields()
                || command.hasAdminFields()
                || patch.getCurrentPassword() != null
                || patch.getEmailVerified() != null) {
            throw new AccessDeniedException("Password reset credentials can only change the password.");
        }
    }

    private void completePasswordReset(final User user, final UserPatchForm patch) {
        final AccountCodeAuthenticationToken otp = accountCodeOf(user.getId());
        passwordResetService.completePasswordReset(
                user.getEmail(),
                otp.getCode(),
                patch.getPassword(),
                patch.getPasswordConfirm());
    }

    /** Only the token built from {@code Basic email:code} carries the code; {@code getCredentials()} is erased. */
    private static AccountCodeAuthenticationToken accountCodeOf(final long userId) {
        final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof AccountCodeAuthenticationToken otp)
                || otp.getPrincipal().getUserId() != userId) {
            throw new AccessDeniedException("You do not have permission to perform this action.");
        }
        return otp;
    }

    private void validatePasswordReset(final UserPatchForm patch) {
        final PasswordResetForm form = new PasswordResetForm();
        form.setPassword(patch.getPassword());
        form.setPasswordConfirm(patch.getPasswordConfirm());
        formValidationSupport.validate(form, ValidationGroups.OnPasswordReset.class);
    }

    private void validatePasswordChange(final UserPatchForm patch) {
        final ProfilePasswordChangeForm passwordForm = new ProfilePasswordChangeForm();
        passwordForm.setCurrentPassword(patch.getCurrentPassword());
        passwordForm.setPassword(patch.getPassword());
        passwordForm.setPasswordConfirm(patch.getPasswordConfirm());
        formValidationSupport.validate(passwordForm, ValidationGroups.OnProfilePassword.class);
    }

    private static LocalDate toBirthDate(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return LocalDate.parse(raw.trim());
    }
}
