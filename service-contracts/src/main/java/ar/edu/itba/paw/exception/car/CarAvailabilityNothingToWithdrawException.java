package ar.edu.itba.paw.exception.car;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;

/** Raised when an owner withdraws a range of days and the car offers none of them. */
public final class CarAvailabilityNothingToWithdrawException extends RydenException {

    public CarAvailabilityNothingToWithdrawException() {
        super(MessageKeys.CAR_AVAILABILITY_NOTHING_TO_WITHDRAW);
    }
}
