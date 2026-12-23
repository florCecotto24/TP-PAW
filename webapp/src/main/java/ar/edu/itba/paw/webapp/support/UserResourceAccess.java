package ar.edu.itba.paw.webapp.support;

import org.springframework.beans.factory.annotation.Autowired;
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
 * They back the {@code @PreAuthorize} of the JAX-RS resources, so Spring Security checks them before the
 * resource method runs; {@code AccessDeniedExceptionMapper} turns a denial into a 401 without a session and a
 * 403 with one. Which fields of a user each caller may change depends on the PATCH body, so
 * {@code UserService#patchUser} checks it.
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
}
