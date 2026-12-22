package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/** Raised when a car's gallery has no picture with that id: it does not exist or belongs to another car. */
public final class CarPictureNotFoundException extends RydenException {

    public CarPictureNotFoundException() {
        super(MessageKeys.CAR_PICTURE_NOT_FOUND);
    }
}
