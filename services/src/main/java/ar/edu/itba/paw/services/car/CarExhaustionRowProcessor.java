package ar.edu.itba.paw.services.car;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.persistence.car.CarDao;
import ar.edu.itba.paw.services.reservation.ReservationService;

/**
 * The status changes of one car that runs out of bookable days, or gets some back. Apart from
 * {@link CarServiceImpl} so the Spring proxy gives each car of the sweep its own transaction (self-invocation
 * would not).
 */
@Component
public class CarExhaustionRowProcessor {

    private final CarDao carDao;
    private final CarAvailabilityService carAvailabilityService;
    private final CarService carService;
    private final CarListingPolicyService carListingPolicyService;
    private final ReservationService reservationService;

    @Autowired
    public CarExhaustionRowProcessor(
            final CarDao carDao,
            @Lazy final CarAvailabilityService carAvailabilityService,
            @Lazy final CarService carService,
            final CarListingPolicyService carListingPolicyService,
            @Lazy final ReservationService reservationService) {
        this.carDao = carDao;
        this.carAvailabilityService = carAvailabilityService;
        this.carService = carService;
        this.carListingPolicyService = carListingPolicyService;
        this.reservationService = reservationService;
    }

    /**
     * Moves the car to {@link Car.Status#UNAVAILABLE} iff, under a write lock, it is still
     * {@link Car.Status#ACTIVE}, still has no bookable day (the owner may have published a new period after the
     * sweep read it) and no reservation of it waits for its payment: paying or changing one takes an ACTIVE car.
     *
     * @return {@code true} when the status changed
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean markUnavailableIfExhausted(final long carId, final Instant now) {
        carDao.lockForReservationWrite(carId);
        return hasNothingLeftToOffer(carId, now)
                && carDao.updateCarStatusIfCurrent(carId, Car.Status.UNAVAILABLE, Car.Status.ACTIVE);
    }

    /**
     * Whether an {@link Car.Status#ACTIVE} car would go to {@link Car.Status#UNAVAILABLE}. The caller holds the lock of
     * the car.
     */
    @Transactional(readOnly = true)
    public boolean isExhausted(final long carId, final Instant now) {
        return hasNothingLeftToOffer(carId, now);
    }

    /**
     * Takes the car out of {@link Car.Status#UNAVAILABLE} iff, under its lock, it has a bookable day: to
     * {@link Car.Status#ACTIVE}, or to {@link Car.Status#LACK_DOC} when it misses a requirement.
     *
     * @return {@code true} when the status changed
     */
    @Transactional
    public boolean republishIfBookable(final long carId, final Instant now) {
        carService.lockForStatusWrite(carId);
        final Optional<Car> unavailable = carDao.getCarById(carId)
                .filter(car -> car.getStatus() == Car.Status.UNAVAILABLE);
        if (unavailable.isEmpty() || !hasBookableDay(carId, now)) {
            return false;
        }
        final Car car = unavailable.get();
        final Car.Status next =
                carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()).isEmpty()
                        ? Car.Status.ACTIVE
                        : Car.Status.LACK_DOC;
        return carDao.updateCarStatusIfCurrent(carId, next, Car.Status.UNAVAILABLE);
    }

    /** {@link #republishIfBookable} in its own transaction, for a caller whose own has just committed. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean republishInNewTransaction(final long carId, final Instant now) {
        return republishIfBookable(carId, now);
    }

    private boolean hasNothingLeftToOffer(final long carId, final Instant now) {
        return !hasBookableDay(carId, now) && !hasUnpaidReservation(carId);
    }

    private boolean hasUnpaidReservation(final long carId) {
        return reservationService.findBlockingReservationsByCarId(carId).stream()
                .anyMatch(reservation -> reservation.getStatus() == Reservation.Status.PENDING);
    }

    private boolean hasBookableDay(final long carId, final Instant now) {
        return carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(carId), now)
                .getOrDefault(carId, false);
    }
}
