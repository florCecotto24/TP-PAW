package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;

public final class DuplicatePlateException extends CarValidationException {

    public DuplicatePlateException(final String plate) {
        super(MessageKeys.CAR_PLATE_ALREADY_EXISTS, plate);
    }

    private DuplicatePlateException(final String plate, final Throwable cause) {
        super(cause, MessageKeys.CAR_PLATE_ALREADY_EXISTS, plate);
    }

    public static DuplicatePlateException wrapping(final String plate, final Throwable cause) {
        return new DuplicatePlateException(plate, cause);
    }
}
