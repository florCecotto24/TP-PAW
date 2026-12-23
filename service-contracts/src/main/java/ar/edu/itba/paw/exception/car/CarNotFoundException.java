package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/** Raised when an operation names a car id that does not exist, or that is not one of the caller's cars. */
public final class CarNotFoundException extends RydenException {

    private final long carId;

    public CarNotFoundException(final long carId) {
        super(MessageKeys.CAR_NOT_FOUND);
        this.carId = carId;
    }

    public long getCarId() {
        return carId;
    }
}
