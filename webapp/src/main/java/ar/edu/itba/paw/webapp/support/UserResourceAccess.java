package ar.edu.itba.paw.webapp.support;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.form.user.UserCreateForm;
import ar.edu.itba.paw.webapp.security.auth.AuthenticationAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Authorization predicates for user profile resources.
 *
 * <p>The {@code is*} boolean methods are the primary API: they back {@code @PreAuthorize} on the
 * JAX-RS resources, so Spring Security's method-security interceptor enforces them declaratively
 * before the resource method runs, throwing {@link AccessDeniedException} on denial (mapped to a
 * 401/403 {@code vnd.paw.error} body by {@code AccessDeniedExceptionMapper}). The {@code require*}
 * methods remain only for the checks that are conditional on parsed request-body content — e.g.
 * {@code UserController#patchUser} routes password/profile/admin fields to different checks
 * depending on which fields the caller actually sent, which cannot be a single method-level
 * precondition.
 */
@Component
public final class UserResourceAccess {

    private static final String ACCESS_DENIED_MESSAGE = "You do not have permission to perform this action.";

    private final ReservationService reservationService;
    private final UserService userService;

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
     * The contact details of a user: themselves, an admin, or the other side of a reservation between both.
     * A signed-in viewer passes for a user that does not exist, so the resource's own lookup answers the 404.
     */
    public boolean canViewContact(final long userId, final RydenUserDetails viewer) {
        return isSelfOrAdmin(userId, viewer)
                || (viewer != null && (reservationService.existsReservationBetween(viewer.getUserId(), userId)
                        || userService.getUserById(userId).isEmpty()));
    }

    public void requireSelfOrAdmin(final long userId, final RydenUserDetails viewer) {
        if (!isSelfOrAdmin(userId, viewer)) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
    }

    public void requireAdmin() {
        if (!isAdmin()) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
    }
}
