package ar.edu.itba.paw.services.car;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.user.User;

/**
 * What a car needs to be on the market, and owner mutation guards. No DAO of its own: the owner and the photos are
 * asked to {@link ar.edu.itba.paw.services.user.UserService} and {@link CarPictureService}.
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
     * The same check for every car of {@code owner}, with one photo-count query for the whole set.
     * Cars that already meet every requirement are absent from the map.
     */
    Map<Long, CarActivationRequirement> findMissingActivationRequirements(Collection<Car> cars, User owner);

    /**
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when bytes/type are invalid
     */
    void assertInsurancePayloadValid(String contentType, byte[] data);
}
