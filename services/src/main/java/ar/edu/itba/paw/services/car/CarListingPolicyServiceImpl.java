package ar.edu.itba.paw.services.car;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.util.media.BinaryMagicBytes;
import ar.edu.itba.paw.services.user.UserReadinessService;
import ar.edu.itba.paw.services.user.UserService;

@Service
public class CarListingPolicyServiceImpl implements CarListingPolicyService {

    private final UserService userService;
    private final UserReadinessService userReadinessService;
    private final CarPictureService carPictureService;

    @Autowired
    public CarListingPolicyServiceImpl(
            final UserService userService,
            final UserReadinessService userReadinessService,
            final CarPictureService carPictureService) {
        this.userService = userService;
        this.userReadinessService = userReadinessService;
        this.carPictureService = carPictureService;
    }

    @Override
    @Transactional(readOnly = true)
    public void requireOwnerNotBlocked(final long ownerId) {
        final Optional<User> ownerOpt = userService.getUserById(ownerId);
        if (ownerOpt.isPresent() && ownerOpt.get().isBlocked()) {
            throw new CarValidationException(MessageKeys.CAR_MUTATION_OWNER_BLOCKED);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarActivationRequirement> findMissingActivationRequirement(final Car car, final User owner) {
        final Optional<CarActivationRequirement> withoutPhotos = missingBeforePhotos(car, owner);
        if (withoutPhotos.isPresent()) {
            return withoutPhotos;
        }
        if (carPictureService.countPhotosByCarId(car.getId()) == 0) {
            return Optional.of(CarActivationRequirement.PHOTO);
        }
        return Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, CarActivationRequirement> findMissingActivationRequirements(
            final Collection<Car> cars, final User owner) {
        if (cars == null || cars.isEmpty()) {
            return Map.of();
        }
        final Map<Long, CarActivationRequirement> missing = new HashMap<>();
        final List<Car> needingPhotos = new ArrayList<>();
        for (final Car car : cars) {
            final Optional<CarActivationRequirement> withoutPhotos = missingBeforePhotos(car, owner);
            if (withoutPhotos.isPresent()) {
                missing.put(car.getId(), withoutPhotos.get());
            } else {
                needingPhotos.add(car);
            }
        }
        if (needingPhotos.isEmpty()) {
            return missing;
        }
        final Map<Long, Long> photoCounts = carPictureService.countPhotosByCarIds(
                needingPhotos.stream().map(Car::getId).toList());
        for (final Car car : needingPhotos) {
            if (photoCounts.getOrDefault(car.getId(), 0L) == 0L) {
                missing.put(car.getId(), CarActivationRequirement.PHOTO);
            }
        }
        return missing;
    }

    private Optional<CarActivationRequirement> missingBeforePhotos(final Car car, final User owner) {
        if (!userReadinessService.hasValidCbu(owner)) {
            return Optional.of(CarActivationRequirement.CBU);
        }
        if (owner.getIdentityFileId().isEmpty()) {
            return Optional.of(CarActivationRequirement.IDENTITY);
        }
        if (car.getInsuranceFileId().isEmpty()) {
            return Optional.of(CarActivationRequirement.INSURANCE);
        }
        if (car.getCarModel().isEmpty()) {
            return Optional.of(CarActivationRequirement.MODEL);
        }
        return Optional.empty();
    }

    /**
     * Deliberately NOT {@code @Transactional}: validates bytes/content-type in memory (no persistence).
     */
    @Override
    public void assertInsurancePayloadValid(final String contentType, final byte[] data) {
        if (data == null || data.length == 0) {
            throw new CarValidationException(MessageKeys.CAR_INSURANCE_INVALID);
        }
        if (!StoredFile.isAllowedPaymentReceiptContentType(contentType)
                || !BinaryMagicBytes.matchesDeclared(contentType, data)) {
            throw new CarValidationException(MessageKeys.CAR_INSURANCE_INVALID);
        }
    }
}
