package ar.edu.itba.paw.services.car;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.services.user.UserReadinessService;
import ar.edu.itba.paw.services.user.UserService;

@ExtendWith(MockitoExtension.class)
class CarListingPolicyServiceImplTest {

    private static final long OWNER_ID = 7L;
    private static final long CAR_ID = 42L;

    @Mock
    private UserService userService;

    @Mock
    private UserReadinessService userReadinessService;

    @Mock
    private CarPictureService carPictureService;

    private CarListingPolicyServiceImpl policyService;

    @BeforeEach
    void setUp() {
        policyService = new CarListingPolicyServiceImpl(userService, userReadinessService, carPictureService);
    }

    @Test
    void testABlockedOwnerIsRejected() {
        // 1.Arrange
        final User owner = User.builder().id(OWNER_ID).email("o@example.com").forename("O").surname("W").build();
        owner.block(UserBlockReason.ADMIN);
        Mockito.when(userService.getUserById(OWNER_ID)).thenReturn(Optional.of(owner));

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class, () -> policyService.requireOwnerNotBlocked(OWNER_ID));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_MUTATION_OWNER_BLOCKED, thrown.getMessageCode());
    }

    @Test
    void testACarOfAnOwnerWithoutCbuLacksIt() {
        // 1.Arrange
        final User owner = owner(true);
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(false);

        // 2.Act
        final Optional<CarActivationRequirement> missing =
                policyService.findMissingActivationRequirement(carOf(owner, true), owner);

        // 3.Assert
        Assertions.assertEquals(Optional.of(CarActivationRequirement.CBU), missing);
    }

    @Test
    void testACarOfAnOwnerWithoutIdentityLacksIt() {
        // 1.Arrange
        final User owner = owner(false);
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(true);

        // 2.Act
        final Optional<CarActivationRequirement> missing =
                policyService.findMissingActivationRequirement(carOf(owner, true), owner);

        // 3.Assert
        Assertions.assertEquals(Optional.of(CarActivationRequirement.IDENTITY), missing);
    }

    @Test
    void testACarWithoutInsuranceLacksIt() {
        // 1.Arrange
        final User owner = owner(true);
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(true);

        // 2.Act
        final Optional<CarActivationRequirement> missing =
                policyService.findMissingActivationRequirement(carOf(owner, false), owner);

        // 3.Assert
        Assertions.assertEquals(Optional.of(CarActivationRequirement.INSURANCE), missing);
    }

    @Test
    void testACarWithoutAModelLacksIt() {
        // 1.Arrange
        final User owner = owner(true);
        final Car car = carOf(owner, true);
        car.setCarModel(null);
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(true);

        // 2.Act
        final Optional<CarActivationRequirement> missing =
                policyService.findMissingActivationRequirement(car, owner);

        // 3.Assert
        Assertions.assertEquals(Optional.of(CarActivationRequirement.MODEL), missing);
    }

    @Test
    void testACarWithoutPhotosLacksOne() {
        // 1.Arrange
        final User owner = owner(true);
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(true);
        Mockito.when(carPictureService.countPhotosByCarId(CAR_ID)).thenReturn(0L);

        // 2.Act
        final Optional<CarActivationRequirement> missing =
                policyService.findMissingActivationRequirement(carOf(owner, true), owner);

        // 3.Assert
        Assertions.assertEquals(Optional.of(CarActivationRequirement.PHOTO), missing);
    }

    @Test
    void testABatchOfCarsReadsThePhotoCountsOnce() {
        // 1.Arrange
        final User owner = owner(true);
        final Car withPhotos = carOf(owner, true);
        final Car withoutPhotos = Car.builder()
                .id(43L)
                .owner(owner)
                .plate("BB000BB")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        withoutPhotos.setCarModel(withPhotos.getCarModel().orElseThrow());
        withoutPhotos.setInsuranceFile(withPhotos.getInsuranceFile().orElseThrow());
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(true);
        Mockito.when(carPictureService.countPhotosByCarIds(List.of(CAR_ID, 43L)))
                .thenReturn(Map.of(CAR_ID, 2L));

        // 2.Act
        final Map<Long, CarActivationRequirement> missing =
                policyService.findMissingActivationRequirements(List.of(withPhotos, withoutPhotos), owner);

        // 3.Assert
        Assertions.assertEquals(Map.of(43L, CarActivationRequirement.PHOTO), missing);
    }

    @Test
    void testACarWithEveryRequirementLacksNothing() {
        // 1.Arrange
        final User owner = owner(true);
        Mockito.when(userReadinessService.hasValidCbu(owner)).thenReturn(true);
        Mockito.when(carPictureService.countPhotosByCarId(CAR_ID)).thenReturn(1L);

        // 2.Act
        final Optional<CarActivationRequirement> missing =
                policyService.findMissingActivationRequirement(carOf(owner, true), owner);

        // 3.Assert
        Assertions.assertEquals(Optional.empty(), missing);
    }

    private static User owner(final boolean withIdentity) {
        final User owner = User.identities(OWNER_ID, "o@example.com", "O", "W");
        if (withIdentity) {
            owner.setIdentityFile(document(5L, owner));
        }
        return owner;
    }

    private static Car carOf(final User owner, final boolean withInsurance) {
        final Car car = Car.builder()
                .id(CAR_ID)
                .owner(owner)
                .plate("AA000AA")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        car.setCarModel(CarModel.builder().id(8L).name("Cronos").type(Car.Type.SEDAN)
                .brand(CarBrand.builder().id(3L).name("Fiat").build()).build());
        if (withInsurance) {
            car.setInsuranceFile(document(7L, owner));
        }
        return car;
    }

    private static StoredFile document(final long id, final User owner) {
        return StoredFile.identified(id, owner, "document.pdf", "application/pdf", new byte[]{1}, null);
    }

    @Test
    void testAnInsuranceWhoseBytesAreNotOfItsTypeIsRejected() {
        // 1.Arrange
        final byte[] notAPdf = {1, 2, 3, 4};

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class,
                () -> policyService.assertInsurancePayloadValid("application/pdf", notAPdf));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_INSURANCE_INVALID, thrown.getMessageCode());
    }
}
