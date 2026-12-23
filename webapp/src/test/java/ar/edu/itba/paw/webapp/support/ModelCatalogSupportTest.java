package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.Optional;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.car.CarMarketInsightService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.AdminService;

@ExtendWith(MockitoExtension.class)
class ModelCatalogSupportTest {

    @Mock
    private CarBrandService carBrandService;
    @Mock
    private CarModelService carModelService;
    @Mock
    private CarService carService;
    @Mock
    private CarMarketInsightService carMarketInsightService;
    @Mock
    private AdminService adminService;
    @Mock
    private ReservationService reservationService;

    @Mock
    private ReservationAvailabilityService reservationAvailabilityService;

    private ModelCatalogSupport support;

    @BeforeEach
    void setUp() {
        support = new ModelCatalogSupport(
                carBrandService, carModelService, carMarketInsightService, adminService,
                new CarResourceAccess(carService, reservationService, reservationAvailabilityService));
    }

    @Test
    void testPriceInsightHidesACarTheViewerCannotRead() {
        // 1.Arrange: a paused car of this very model, asked for anonymously
        final long modelId = 7L;
        Mockito.when(carModelService.findById(modelId)).thenReturn(Optional.of(modelOfBrand(3L)));
        final long excludeCarId = 55L;
        final Car car = Car.builder()
                .id(excludeCarId)
                .owner(User.identities(10L, "owner@example.com", "Owner", "User"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.PAUSED)
                .build();
        Mockito.when(carService.getCarById(excludeCarId)).thenReturn(Optional.of(car));

        // 2.Act / 3.Assert: the same 404 as a car that does not exist
        Assertions.assertThrows(CarNotFoundException.class,
                () -> support.priceInsightResponse(3L, modelId, excludeCarId, null, null));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void testWithoutAUrnThereIsNoModelId(final String modelUri) {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertNull(support.optionalModelId(modelUri));
    }

    @Test
    void testTheUrnOfAModelGivesItsId() {
        // 1.Arrange
        Mockito.when(carModelService.findById(7L)).thenReturn(Optional.of(modelOfBrand(3L)));

        // 2.Act
        final Long modelId = support.optionalModelId("http://localhost/paw-2026a-08/api/brands/3/models/7");

        // 3.Assert
        Assertions.assertEquals(7L, modelId);
    }

    @Test
    void testAModelNamedUnderAnotherBrandIsNotFound() {
        // 1.Arrange
        Mockito.when(carModelService.findById(7L)).thenReturn(Optional.of(modelOfBrand(3L)));

        // 2.Act / 3.Assert
        Assertions.assertThrows(
                CarModelNotFoundException.class, () -> support.optionalModelId("/brands/4/models/7"));
    }

    private static CarModel modelOfBrand(final long brandId) {
        return CarModel.builder()
                .id(7L).brand(CarBrand.builder().id(brandId).name("Fiat").validated(true).build())
                .name("Cronos").type(Car.Type.SEDAN).validated(true)
                .build();
    }

    @Test
    void testListModelsReturnsNoContentForAPendingBrandWithoutValidatedModels() {
        // 1.Arrange
        Mockito.when(carBrandService.findById(3L))
                .thenReturn(Optional.of(CarBrand.builder().id(3L).name("Fiat").validated(false).build()));
        Mockito.when(carModelService.findPage(3L, true, 0, 10))
                .thenReturn(new Page<>(List.of(), 1, 10, 0));

        // 2.Act
        final Response response = support.listModels(
                3L, null, PaginationParams.resolve(1, null, 10, 10), null);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testListModelsThrowsNotFoundForAMissingBrand() {
        // 1.Arrange
        Mockito.when(carBrandService.findById(3L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarBrandNotFoundException.class, () -> support.listModels(
                3L, null, PaginationParams.resolve(1, null, 10, 10), null));
    }
}
