package ar.edu.itba.paw.exception.admin;

import ar.edu.itba.paw.exception.MessageKeys;

/** Raised when an administrator tries to release the admin pause of a car they own: another one has to. */
public final class AdminCannotResumeOwnCarException extends AdminException {

    private final long carId;

    public AdminCannotResumeOwnCarException(final long carId) {
        super(MessageKeys.ADMIN_RESUME_CANNOT_RESUME_OWN_CAR);
        this.carId = carId;
    }

    public long getCarId() {
        return carId;
    }
}
