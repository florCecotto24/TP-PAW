package ar.edu.itba.paw.services.car;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.dto.PublishCarRequest;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarPublishPrerequisitesMissingException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.services.user.UserReadinessService;
import ar.edu.itba.paw.services.user.UserService;

@ExtendWith(MockitoExtension.class)
class CarPublishingServiceImplTest {

    private static final long OWNER_ID = 42L;
    private static final long MODEL_ID = 7L;
    private static final long BRAND_ID = 3L;
    private static final long PUBLISHED_CAR_ID = 100L;

    @Mock
    private CarService carService;
    @Mock
    private CarBrandService carBrandService;
    @Mock
    private CarModelService carModelService;
    @Mock
    private UserService userService;
    @Mock
    private UserReadinessService userReadinessService;
    @Mock
    private AdminService adminService;
    @Mock
    private CarPictureService carPictureService;

    @InjectMocks
    private CarPublishingServiceImpl carPublishingService;

    private static User owner(final UserRole role) {
        return User.builder()
                .id(OWNER_ID)
                .email("o@test.com")
                .forename("O")
                .surname("O")
                .userRole(role)
                .build();
    }

    private static CarBrand brand(final boolean validated) {
        return CarBrand.builder().id(BRAND_ID).name("Toyota").validated(validated).build();
    }

    private static CarModel model(final boolean validated) {
        return CarModel.builder()
                .id(MODEL_ID)
                .brand(brand(true))
                .name("Corolla")
                .validated(validated)
                .type(Car.Type.SEDAN)
                .build();
    }

    private static PublishCarRequest requestByName() {
        return request().brand("Toyota").model("Corolla").type(Car.Type.SEDAN).build();
    }

    private static PublishCarRequest requestById() {
        return request().modelId(MODEL_ID).build();
    }

    private static PublishCarRequest.Builder request() {
        return PublishCarRequest.builder()
                .plate("AA123BB")
                .year(2020)
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .description("desc");
    }

    private static Car publishedCar() {
        return Car.builder()
                .id(PUBLISHED_CAR_ID)
                .owner(owner(UserRole.USER))
                .plate("AA123BB")
                .year(2020)
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .build();
    }

    private void stubOwnerReadyToPublish() {
        final User user = owner(UserRole.USER);
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(user));
        Mockito.when(userReadinessService.meetsPublishingPrerequisites(user)).thenReturn(true);
    }

    private void stubCarPublishedWithTheModel(final Car car) {
        Mockito.when(carService.publishCar(
                        OWNER_ID, "AA123BB", MODEL_ID, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL, "desc",
                        List.of(), null, null, null))
                .thenReturn(car);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testPublishByNameUsesTheModelOfThatName(final boolean validated) {
        // 1.Arrange
        final Car car = publishedCar();
        stubOwnerReadyToPublish();
        Mockito.when(carBrandService.findOrCreateUnvalidated("Toyota")).thenReturn(Optional.of(brand(validated)));
        Mockito.when(carModelService.findOrCreateUnvalidated(BRAND_ID, "Corolla", Car.Type.SEDAN))
                .thenReturn(Optional.of(model(validated)));
        stubCarPublishedWithTheModel(car);

        // 2.Act
        final CarWithCover published = carPublishingService.publishCar(OWNER_ID, requestByName());

        // 3.Assert
        Assertions.assertSame(car, published.car());
    }

    @Test
    void testPublishByIdUsesThatModelAndReturnsTheCarWithItsCover() {
        // 1.Arrange
        final Car car = publishedCar();
        stubOwnerReadyToPublish();
        Mockito.when(carModelService.findById(MODEL_ID)).thenReturn(Optional.of(model(true)));
        stubCarPublishedWithTheModel(car);
        Mockito.when(carPictureService.findCoverPictureIdsByCarIds(List.of(PUBLISHED_CAR_ID)))
                .thenReturn(Map.of(PUBLISHED_CAR_ID, 9L));

        // 2.Act
        final CarWithCover published = carPublishingService.publishCar(OWNER_ID, requestById());

        // 3.Assert
        Assertions.assertEquals(new CarWithCover(car, 9L), published);
    }

    @Test
    void testPublishRejectsAModelIdThatIsNotInTheCatalog() {
        // 1.Arrange
        stubOwnerReadyToPublish();
        Mockito.when(carModelService.findById(MODEL_ID)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(
                CarModelNotFoundException.class,
                () -> carPublishingService.publishCar(OWNER_ID, requestById()));
    }

    @Test
    void testPublishRejectsWhenPublishingPrerequisitesMissing() {
        // 1.Arrange
        final User user = owner(UserRole.USER);
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(user));
        Mockito.when(userReadinessService.meetsPublishingPrerequisites(user)).thenReturn(false);

        // 2.Act / 3.Assert
        Assertions.assertThrows(
                CarPublishPrerequisitesMissingException.class,
                () -> carPublishingService.publishCar(OWNER_ID, requestByName()));
    }
}
