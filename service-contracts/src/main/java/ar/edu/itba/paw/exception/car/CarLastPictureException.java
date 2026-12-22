package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/** Raised when the owner removes the only photo of an active car; a video does not replace it. */
public final class CarLastPictureException extends RydenException {

    private final long carId;

    public CarLastPictureException(final long carId) {
        super(MessageKeys.CAR_PICTURE_LAST_OF_ACTIVE_CAR);
        this.carId = carId;
    }

    public long getCarId() {
        return carId;
    }
}
