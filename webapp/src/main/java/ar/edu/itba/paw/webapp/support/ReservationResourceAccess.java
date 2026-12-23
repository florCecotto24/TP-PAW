package ar.edu.itba.paw.webapp.support;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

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
        return isAdmin() || takesPart(reservationId, viewer);
    }

    /** As {@link #canViewReservation}, but without the admin: only its rider or its owner act on a reservation. */
    public boolean takesPart(final long reservationId, final RydenUserDetails viewer) {
        return viewer != null
                && reservationService.findReservationReusingLoaded(reservationId)
                        .map(reservation -> reservation.isParticipant(viewer.getUserId()))
                        .orElse(true);
    }

    public boolean isRider(final long reservationId, final RydenUserDetails viewer) {
        return viewer != null
                && reservationService.findReservationReusingLoaded(reservationId)
                        .filter(reservation -> reservation.isRider(viewer.getUserId()))
                        .isPresent();
    }

    public boolean isOwner(final long reservationId, final RydenUserDetails viewer) {
        return viewer != null
                && reservationService.findReservationReusingLoaded(reservationId)
                        .filter(reservation -> reservation.isOwner(viewer.getUserId()))
                        .isPresent();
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
}
