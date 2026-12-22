package ar.edu.itba.paw.webapp.support;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.webapp.security.auth.AuthenticationAuthorities;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Authorization predicates for car resources.
 *
 * See {@link UserResourceAccess} for the {@code is*} vs. {@code require*} split rationale. The
 * {@code *ById}
 * variants exist for {@code @PreAuthorize}, which runs before the resource method body loads the
 * {@link Car} entity: they resolve the car themselves with {@link #requireViewableCar}, so a car that
 * does not exist or that the viewer cannot read is a 404, and answer {@code false} (403) when the viewer
 * can read the car but not do that to it.
 *
 * Public browse stays limited to {@link Car.Status#ACTIVE} cars of owners who are not blocked. Reservation riders may also read a car
 * so hypermedia {@code links.car} on reservation DTOs remains followable after the listing is paused
 * or deactivated.
 */
@Component
public final class CarResourceAccess {

    private static final String ACCESS_DENIED_MESSAGE = "You do not have permission to perform this action.";

    private final CarService carService;
    private final ReservationService reservationService;
    private final ReservationAvailabilityService reservationAvailabilityService;

    @Autowired
    public CarResourceAccess(
            final CarService carService,
            final ReservationService reservationService,
            final ReservationAvailabilityService reservationAvailabilityService) {
        this.carService = carService;
        this.reservationService = reservationService;
        this.reservationAvailabilityService = reservationAvailabilityService;
    }

    public boolean isAdmin() {
        return AuthenticationAuthorities.hasAdminRole(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * {@code GET /cars} ({@code @PreAuthorize}), in the order the list resolves its filters: {@code status}
     * without {@code owner} is the admin catalog; {@code similarTo} is public; {@code favoriteOf} is private to
     * that user; {@code status} with {@code owner} is for that owner or an admin, except {@code active}, which
     * is what everyone gets without it. Everything else is public. A blank param counts as absent.
     */
    public boolean canListCars(
            final String owner,
            final String similarTo,
            final String favoriteOf,
            final List<String> status,
            final RydenUserDetails viewer) {
        final Long ownerId = RestUriPaths.optionalId(owner, "users");
        final boolean byStatus = status != null && status.stream().anyMatch(token -> !isBlank(token));
        if (ownerId == null) {
            if (byStatus) {
                return isAdmin();
            }
            if (!isBlank(similarTo)) {
                return true;
            }
            final Long favoritesOf = RestUriPaths.optionalId(favoriteOf, "users");
            return favoritesOf == null || isSelfOrAdmin(favoritesOf, viewer);
        }
        return !byStatus || isOnlyActive(status) || isSelfOrAdmin(ownerId, viewer);
    }

    private static boolean isBlank(final String param) {
        return param == null || param.isBlank();
    }

    private static boolean isOnlyActive(final List<String> status) {
        return status.stream().filter(token -> !isBlank(token)).allMatch(CarRestEnums.toRestName(Car.Status.ACTIVE)::equalsIgnoreCase);
    }

    public boolean isSelfOrAdmin(final long userId, final RydenUserDetails viewer) {
        return viewer != null && (viewer.getUserId() == userId || isAdmin());
    }

    public boolean isOwnerOrAdmin(final Car car, final RydenUserDetails viewer) {
        if (viewer == null) {
            return false;
        }
        if (car.getOwnerId() == viewer.getUserId()) {
            return true;
        }
        return isAdmin();
    }

    /**
     * Only {@link Car.Status#ACTIVE} cars of an owner who is not blocked are readable without
     * owner/admin/rider context, the same cars public browse lists.
     */
    public boolean isPubliclyReadable(final Car car) {
        return car.getStatus() == Car.Status.ACTIVE && !car.getOwner().isBlocked();
    }

    /**
     * Read access to a car item and its public sub-resources ({@code GET /cars/{id}},
     * gallery metadata, availabilities). Non-active cars are visible to the owner, admin, or a
     * signed-in rider who has any reservation for that car.
     */
    public boolean canViewCar(final Car car, final RydenUserDetails viewer) {
        if (isPubliclyReadable(car) || isOwnerOrAdmin(car, viewer)) {
            return true;
        }
        return viewer != null
                && reservationService.existsRiderReservationForCar(viewer.getUserId(), car.getId());
    }

    public boolean canViewCarById(final long carId, final RydenUserDetails viewer) {
        return carService.getCarById(carId).map(car -> canViewCar(car, viewer)).orElse(true);
    }

    /** Read predicate for already-resolved related-resource ids; missing cars are not viewable. */
    public boolean canViewExistingCarById(final long carId, final RydenUserDetails viewer) {
        return carService.getCarById(carId).map(car -> canViewCar(car, viewer)).orElse(false);
    }

    /**
     * Loads a car for public read sub-resources ({@code GET /cars/{id}/…}). Missing cars and cars the
     * viewer cannot read both raise {@link CarNotFoundException} so "not found" masks "forbidden".
     */
    public Car requireViewableCar(final long carId, final RydenUserDetails viewer) {
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        if (!canViewCar(car, viewer)) {
            throw new CarNotFoundException(carId);
        }
        return car;
    }

    /**
     * {@code GET /cars/{id}/bookable-segments} ({@code @PreAuthorize}): the bookable days are public; every
     * offered day ({@code offered=true}: reserved days, a paused car) is for the owner and admins.
     */
    public boolean canListBookableSegments(final long carId, final boolean offered, final RydenUserDetails viewer) {
        return !offered || viewer != null && isOwnerOrAdmin(requireViewableCar(carId, viewer), viewer);
    }

    /**
     * Who gets {@code GET /cars/{id}/availabilities/{availabilityId}} with the private type, which carries the
     * street number of the pickup point: the owner, an admin, and the rider of a reservation priced with that
     * period once its payment receipt is in, as in the mails.
     */
    public boolean canViewPrivateAvailability(
            final Car car, final long availabilityId, final RydenUserDetails viewer) {
        return isOwnerOrAdmin(car, viewer)
                || viewer != null && reservationAvailabilityService.isPaidByRider(availabilityId, viewer.getUserId());
    }

    /**
     * Whether the viewer has a reservation priced with that period: it is their pickup snapshot, so they read it
     * even if it is no longer current.
     */
    public boolean isRiderOfAvailability(final long availabilityId, final RydenUserDetails viewer) {
        return viewer != null && reservationAvailabilityService.isReservedByRider(availabilityId, viewer.getUserId());
    }

    public void requireCanViewCar(final Car car, final RydenUserDetails viewer) {
        if (!canViewCar(car, viewer)) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
    }

    public boolean isOwner(final Car car, final RydenUserDetails viewer) {
        return viewer != null && car.getOwnerId() == viewer.getUserId();
    }

    /** Owner gate for mutations: 404 for a car the viewer cannot read, {@code false} (403) for one they can. */
    public boolean isOwnerById(final long carId, final RydenUserDetails viewer) {
        return isOwner(requireViewableCar(carId, viewer), viewer);
    }

    /** Owner-or-admin gate, with the same 404 and 403 as {@link #isOwnerById}. */
    public boolean isOwnerOrAdminById(final long carId, final RydenUserDetails viewer) {
        return isOwnerOrAdmin(requireViewableCar(carId, viewer), viewer);
    }

    public void requireOwner(final Car car, final RydenUserDetails viewer) {
        if (!isOwner(car, viewer)) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
    }

    public void requireAdmin() {
        if (!isAdmin()) {
            throw new AccessDeniedException(ACCESS_DENIED_MESSAGE);
        }
    }
}
