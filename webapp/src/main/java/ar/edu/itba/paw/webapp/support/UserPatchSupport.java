package ar.edu.itba.paw.webapp.support;

import java.time.LocalDate;
import java.util.Locale;

import javax.ws.rs.NotAuthorizedException;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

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
import ar.edu.itba.paw.webapp.form.user.ProfilePasswordChangeForm;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.security.auth.AuthenticationAuthorities;
import ar.edu.itba.paw.webapp.security.auth.PasswordResetOtpAuthenticationToken;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;
import ar.edu.itba.paw.webapp.security.jwt.BearerChallenge;
import ar.edu.itba.paw.webapp.validation.ValidationGroups;

/**
 * Maps {@link UserPatchForm} to {@link UserPatchCommand} and applies the code-request / password OTP /
 * profile / admin branches so {@code UserController} only routes the PATCH.
 *
 * <p>{@code PATCH /users/*} is open without a session for the two code requests only
 * ({@code {"password": null}} and {@code {"emailVerified": false}}); any other anonymous body is a 401.
 */
@Component
public final class UserPatchSupport {

    private final UserService userService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final FormValidationSupport formValidationSupport;
    private final UserResourceAccess userResourceAccess;
    private final UserRepresentationSupport userRepresentationSupport;

    public UserPatchSupport(
            final UserService userService,
            final PasswordResetService passwordResetService,
            final EmailVerificationService emailVerificationService,
            final FormValidationSupport formValidationSupport,
            final UserResourceAccess userResourceAccess,
            final UserRepresentationSupport userRepresentationSupport) {
        this.userService = userService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.formValidationSupport = formValidationSupport;
        this.userResourceAccess = userResourceAccess;
        this.userRepresentationSupport = userRepresentationSupport;
    }

    public Response apply(
            final long userId,
            final UserPatchForm patch,
            final RydenUserDetails viewer,
            final Locale locale,
            final UriInfo uriInfo,
            final HttpHeaders httpHeaders) {
        // The password is not erased: the current one keeps working until the mailed code is used,
        // so anyone may ask, and the worst a stranger can do is send mail.
        if (patch.requestsPasswordReset()) {
            passwordResetService.requestPasswordReset(userId, locale);
            return Response.noContent().build();
        }
        if (patch.requestsVerificationCode()) {
            emailVerificationService.requestVerificationCode(userId, locale);
            return Response.noContent().build();
        }
        if (viewer == null) {
            throw new NotAuthorizedException("Authentication required.", BearerChallenge.DEFAULT);
        }
        final User user = userService.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        final UserPatchCommand command = toPatchCommand(patch);
        final boolean passwordResetOtpPatch = isPasswordResetOtpPatch();
        assertPasswordResetOtpPatchAllowed(patch, command);

        // Authorize profile/admin fields before any mutation so a password+admin body cannot
        // commit the password and then 403 on the admin facet.
        if (!passwordResetOtpPatch && (command.hasProfileFields() || command.hasAdminFields())) {
            userService.assertCanPatchUser(userId, command, viewer.getUserId());
        }

        if (passwordResetOtpPatch || patch.getPassword() != null) {
            applyPasswordPatch(user, patch, viewer);
        }
        if (!passwordResetOtpPatch && (command.hasProfileFields() || command.hasAdminFields())) {
            userService.patchUser(userId, command, viewer.getUserId());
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
        return builder.build();
    }

    public boolean isPasswordResetOtpPatch() {
        return AuthenticationAuthorities.hasPasswordResetOtp(SecurityContextHolder.getContext().getAuthentication());
    }

    public void assertPasswordResetOtpPatchAllowed(
            final UserPatchForm patch,
            final UserPatchCommand command) {
        if (!isPasswordResetOtpPatch()) {
            return;
        }
        if (command.hasProfileFields() || command.hasAdminFields() || patch.getCurrentPassword() != null) {
            throw new AccessDeniedException("Password reset credentials can only change the password.");
        }
    }

    public void applyPasswordPatch(
            final User user,
            final UserPatchForm patch,
            final RydenUserDetails viewer) {
        final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (AuthenticationAuthorities.hasPasswordResetOtp(authentication)) {
            // Only the token built from Basic email:code carries the code; getCredentials() is erased.
            if (!(authentication instanceof PasswordResetOtpAuthenticationToken otp)
                    || otp.getPrincipal().getUserId() != user.getId()) {
                throw new AccessDeniedException("You do not have permission to perform this action.");
            }
            passwordResetService.completePasswordReset(
                    user.getEmail(),
                    otp.getResetCode(),
                    patch.getPassword(),
                    patch.getPasswordConfirm());
            return;
        }

        userResourceAccess.requireSelf(user.getId(), viewer);
        final ProfilePasswordChangeForm passwordForm = new ProfilePasswordChangeForm();
        passwordForm.setCurrentPassword(patch.getCurrentPassword());
        passwordForm.setPassword(patch.getPassword());
        passwordForm.setPasswordConfirm(patch.getPasswordConfirm());
        formValidationSupport.validate(passwordForm, ValidationGroups.OnProfilePassword.class);
        userService.changePassword(
                user.getId(),
                passwordForm.getCurrentPassword(),
                passwordForm.getPassword(),
                passwordForm.getPasswordConfirm());
    }

    private static LocalDate toBirthDate(final String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return LocalDate.parse(raw.trim());
    }
}
