package ar.edu.itba.paw.webapp.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.webapp.security.auth.AuthenticationAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Authorization predicates for the reservation resources, called from their {@code @PreAuthorize}. Which
 * participant may change which field of a reservation depends on the PATCH body, so the reservation service
 * checks it.
 */
@Component
public final class ReservationResourceAccess {

    private static final String ACCESS_DENIED_MESSAGE = "You do not have permission to perform this action.";

    private final ReservationService reservationService;

    @Autowired
    public ReservationResourceAccess(final ReservationService reservationService) {
        this.reservationService = reservationService;
    }

    public boolean isAdmin() {
        return AuthenticationAuthorities.hasAdminRole(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * A signed-in user may view a reservation they take part in. A reservation that does not exist passes, so
     * the resource answers 404 to everyone, as it does to an admin; 403 is only for one that exists and is not
     * theirs.
     */
    public boolean canViewReservation(final long reservationId, final RydenUserDetails viewer) {
        if (isAdmin()) {
            return true;
        }
        if (viewer == null) {
            return false;
        }
        final long userId = viewer.getUserId();
        return reservationService.getRiderReservationById(userId, reservationId).isPresent()
                || reservationService.getOwnerReservationById(userId, reservationId).isPresent()
                || reservationService.getReservationById(reservationId).isEmpty();
    }

    public boolean isRider(final long reservationId, final RydenUserDetails viewer) {
        return viewer != null
                && reservationService.getRiderReservationById(viewer.getUserId(), reservationId).isPresent();
    }

    public boolean isOwner(final long reservationId, final RydenUserDetails viewer) {
        return viewer != null
                && reservationService.getOwnerReservationById(viewer.getUserId(), reservationId).isPresent();
    }

    public boolean isSelfOrAdmin(final long userId, final RydenUserDetails viewer) {
        return viewer != null && (viewer.getUserId() == userId || isAdmin());
    }

    /**
     * {@code GET /reservations} ({@code @PreAuthorize}): with {@code rider} (or else {@code owner}) the list is
     * that user's, for them or an admin; with neither, it is every reservation, for admins only.
     */
    public boolean canListReservations(final String rider, final String owner, final RydenUserDetails viewer) {
        final Long riderId = RestUriPaths.optionalId(rider, "users");
        if (riderId != null) {
            return isSelfOrAdmin(riderId, viewer);
        }
        final Long ownerId = RestUriPaths.optionalId(owner, "users");
        if (ownerId != null) {
            return isSelfOrAdmin(ownerId, viewer);
        }
        return isAdmin();
    }

    public void requireViewReservation(final long reservationId, final RydenUserDetails viewer) {
        if (!canViewReservation(reservationId, viewer)) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
    }

    /** The hat the signed-in participant wears for this reservation; denies otherwise. */
    public ReservationParticipantRole requireParticipantRole(final long reservationId, final RydenUserDetails viewer) {
        if (viewer == null || isAdmin()) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
        if (isRider(reservationId, viewer)) {
            return ReservationParticipantRole.RIDER;
        }
        if (isOwner(reservationId, viewer)) {
            return ReservationParticipantRole.OWNER;
        }
        throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
    }

    public void requireRider(final long reservationId, final RydenUserDetails viewer) {
        if (!isRider(reservationId, viewer)) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
    }

    public void requireOwner(final long reservationId, final RydenUserDetails viewer) {
        if (!isOwner(reservationId, viewer)) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
    }
}
