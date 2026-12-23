package ar.edu.itba.paw.webapp.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.dto.profile.UserPatchCommand;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.form.user.UserCreateForm;
import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.security.auth.AccountCodeAuthenticationToken;
import ar.edu.itba.paw.webapp.security.auth.AuthenticationAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Authorization predicates for user profile resources.
 *
 * They back the {@code @PreAuthorize} of the JAX-RS resources, so Spring Security checks them before the
 * resource method runs; {@code AccessDeniedExceptionMapper} turns a denial into a 401 without a session and a
 * 403 with one. Per-field PATCH predicates live here too and are called from {@link UserPatchSupport}.
 */
@Component
public final class UserResourceAccess {

    private final ReservationService reservationService;
    private final UserService userService;

    @Autowired
    public UserResourceAccess(final ReservationService reservationService, final UserService userService) {
        this.reservationService = reservationService;
        this.userService = userService;
    }

    public boolean isAdmin() {
        return AuthenticationAuthorities.hasAdminRole(SecurityContextHolder.getContext().getAuthentication());
    }

    /** Anyone may register; only an admin may create an account with the {@code admin} role. */
    public boolean canCreateUser(final UserCreateForm form) {
        return form == null || !form.requestsAdminRole() || isAdmin();
    }

    public boolean isSelf(final long userId, final RydenUserDetails viewer) {
        return viewer != null && viewer.getUserId() == userId;
    }

    public boolean isSelfOrAdmin(final long userId, final RydenUserDetails viewer) {
        return isSelf(userId, viewer) || isAdmin();
    }

    /**
     * The private view of a user: themselves or an admin. A signed-in viewer passes for a user that does not
     * exist, so the resource's own lookup answers the 404.
     */
    public boolean canViewPrivate(final long userId, final RydenUserDetails viewer) {
        return isSelfOrAdmin(userId, viewer)
                || (viewer != null && userService.getUserById(userId).isEmpty());
    }

    /**
     * The contact details of a user: themselves, an admin, or the other side of a reservation between both.
     * A signed-in viewer passes for a user that does not exist, so the resource's own lookup answers the 404.
     */
    public boolean canViewContact(final long userId, final RydenUserDetails viewer) {
        return isSelfOrAdmin(userId, viewer)
                || (viewer != null && (reservationService.existsReservationBetween(viewer.getUserId(), userId)
                        || userService.getUserById(userId).isEmpty()));
    }

    /** A verification code can only set {@code emailVerified} to {@code true}, alone, for its own account. */
    public boolean canVerifyEmailWithCode(
            final long userId, final UserPatchForm patch, final UserPatchCommand command) {
        return isEmailVerificationCodeForUser(userId)
                && Boolean.TRUE.equals(patch.getEmailVerified())
                && !command.hasProfileFields()
                && !command.hasAdminFields()
                && patch.getPassword() == null
                && patch.getPasswordConfirm() == null
                && patch.getCurrentPassword() == null;
    }

    /** A password-reset code can only set a new password (and confirmation) for its own account. */
    public boolean canResetPasswordWithCode(
            final long userId, final UserPatchForm patch, final UserPatchCommand command) {
        return isPasswordResetCodeForUser(userId)
                && !command.hasProfileFields()
                && !command.hasAdminFields()
                && patch.getCurrentPassword() == null
                && patch.getEmailVerified() == null;
    }

    /**
     * Per-field permissions for a signed-in {@code PATCH /users/{id}}. Verification is code-only, password and
     * CBU are self-only (even for admins), and admin fields or editing another user's profile require a caller
     * who still holds the admin role.
     */
    public boolean canPatchSignedInUser(
            final long userId,
            final UserPatchForm patch,
            final UserPatchCommand command,
            final RydenUserDetails viewer) {
        if (viewer == null || patch.getEmailVerified() != null) {
            return false;
        }
        final boolean self = isSelf(userId, viewer);
        // Payments and refunds go to the CBU: not even an admin sets it for someone else.
        if ((command.hasPasswordChange() || command.getCbu() != null) && !self) {
            return false;
        }
        final boolean needsAdmin = command.hasAdminFields() || (command.hasProfileFields() && !self);
        return !needsAdmin || isCurrentAdmin(viewer);
    }

    private boolean isCurrentAdmin(final RydenUserDetails viewer) {
        return viewer != null
                && isAdmin()
                && userService.findRolesForUser(viewer.getUserId()).contains(UserRole.ADMIN);
    }

    private static boolean isEmailVerificationCodeForUser(final long userId) {
        final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof AccountCodeAuthenticationToken otp
                && otp.getPrincipal().getUserId() == userId
                && AuthenticationAuthorities.hasEmailVerificationOtp(authentication);
    }

    private static boolean isPasswordResetCodeForUser(final long userId) {
        final Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof AccountCodeAuthenticationToken otp
                && otp.getPrincipal().getUserId() == userId
                && AuthenticationAuthorities.hasPasswordResetOtp(authentication);
    }
}
