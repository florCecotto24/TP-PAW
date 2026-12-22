package ar.edu.itba.paw.services.reservation;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.UserDeletedException;
import ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.reservation.ReservationNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.user.UserService;

/**
 * The checks a rider's booking step repeats under lock: creating a reservation, and storing or confirming its
 * payment, so a rider never books nor pays for a car that stopped being bookable. Runs inside the caller's
 * transaction, which keeps the locks until it commits.
 */
final class ReservationBookingChecks {

    private final UserService userService;
    private final CarService carService;

    ReservationBookingChecks(final UserService userService, final CarService carService) {
        this.userService = userService;
        this.carService = carService;
    }

    /**
     * Locks the rider row and then the car row, and returns the car once both are still bookable: the rider
     * exists and is neither deleted nor blocked, the car is ACTIVE with an approved model and its owner is not
     * blocked.
     *
     * Account deletion locks the same rider row before checking that the user has no active reservations, so
     * either this step commits first and the deletion sees it, or the deletion commits first and this check
     * sees it. The rider goes before the car because the deletion also locks the user before their cars, so the
     * two cannot deadlock. Blocking a user touches neither row, so the owner's flag is read again from the
     * database.
     */
    Car lockBookable(final long riderId, final long carId) {
        final User rider = userService.getUserByIdForUpdate(riderId)
                .orElseThrow(() -> new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_USER_NOT_FOUND));
        if (rider.isDeleted()) {
            throw new UserDeletedException();
        }
        if (rider.isBlocked()) {
            throw ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_RIDER_BLOCKED);
        }
        carService.lockForReservationWrite(carId);
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND));
        if (car.getStatus() != Car.Status.ACTIVE || car.isModelPendingValidation()) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_CAR_NOT_ACTIVE);
        }
        if (userService.isBlocked(car.getOwnerId())) {
            throw ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_OWNER_BLOCKED);
        }
        return car;
    }
}
