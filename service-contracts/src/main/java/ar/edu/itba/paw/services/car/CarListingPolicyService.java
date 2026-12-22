package ar.edu.itba.paw.services.car;

import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.user.User;

/**
 * In-memory listing policy and owner mutation guards.
 * No {@code CarDao} — blocked-owner checks go through {@link ar.edu.itba.paw.services.user.UserService}.
 */
public interface CarListingPolicyService {

    /**
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when the owner is blocked
     */
    void requireOwnerNotBlocked(long ownerId);

    /**
     * The first thing {@code car} lacks to be {@link Car.Status#ACTIVE}, or empty when it has them all. Every
     * path that puts a car on the market asks here, holding the locks of {@link CarService#lockForStatusWrite}.
     */
    Optional<CarActivationRequirement> findMissingActivationRequirement(Car car, User owner);

    /**
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when bytes/type are invalid
     */
    void assertInsurancePayloadValid(String contentType, byte[] data);
}
