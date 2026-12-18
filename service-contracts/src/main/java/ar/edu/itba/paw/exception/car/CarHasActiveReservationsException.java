package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/**
 * Raised when the owner tries to deactivate a car that still has pending, accepted or started reservations:
 * those must be cancelled first, so no rider is left with a booking on a car that no longer exists.
 */
public final class CarHasActiveReservationsException extends RydenException {

    private final long carId;

    public CarHasActiveReservationsException(final long carId) {
        super(MessageKeys.CAR_DEACTIVATE_ACTIVE_RESERVATIONS);
        this.carId = carId;
    }

    public long getCarId() {
        return carId;
    }
}
