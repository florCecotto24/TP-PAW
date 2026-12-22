package ar.edu.itba.paw.services.car;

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
     * @throws ar.edu.itba.paw.exception.car.CarValidationException when bytes/type are invalid
     */
    void assertInsurancePayloadValid(String contentType, byte[] data);
}
