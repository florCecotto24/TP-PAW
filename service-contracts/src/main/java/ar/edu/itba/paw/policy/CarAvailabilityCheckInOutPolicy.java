package ar.edu.itba.paw.policy;

import java.time.LocalTime;

/** Minimum gap between a listing's check-in and check-out times. */
public interface CarAvailabilityCheckInOutPolicy {

    int getMinHoursBetweenCheckInAndCheckOut();

    /**
     * Same calendar-day window as {@code @CheckOutAfterCheckIn}: checkout strictly after check-in.
     */
    boolean hasMinimumGap(LocalTime checkInTime, LocalTime checkOutTime);

    /**
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when check-out is not after check-in, or closer
     *         to it than the minimum gap
     */
    void validateTimes(LocalTime checkInTime, LocalTime checkOutTime);
}
