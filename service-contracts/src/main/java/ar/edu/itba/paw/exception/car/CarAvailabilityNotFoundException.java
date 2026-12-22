package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/**
 * Raised when a car has no availability period with that id to read, edit or withdraw: it does not exist, it is
 * of another car, or it no longer decides any day.
 */
public final class CarAvailabilityNotFoundException extends RydenException {

    private final long availabilityId;

    public CarAvailabilityNotFoundException(final long availabilityId) {
        super(MessageKeys.CAR_AVAILABILITY_NOT_FOUND);
        this.availabilityId = availabilityId;
    }

    public long getAvailabilityId() {
        return availabilityId;
    }
}
