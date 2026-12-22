package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/** An active car would have no photo: its last one is being removed, or it is resumed without any. A video is not one. */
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
