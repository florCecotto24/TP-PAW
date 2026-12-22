package ar.edu.itba.paw.webapp.support;

import java.util.Locale;
import java.util.Optional;

import javax.ws.rs.core.Response;

import javax.ws.rs.BadRequestException;
import org.springframework.security.core.context.SecurityContextHolder;
import ar.edu.itba.paw.webapp.form.catalog.ModelCreateForm;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.car.CarMarketInsightService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.car.CarService;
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

    private ModelCatalogSupport support;

    @BeforeEach
    void setUp() {
        support = new ModelCatalogSupport(
                carBrandService, carModelService, carMarketInsightService, adminService,
                new CatalogResourceAccess(
                        carBrandService, carModelService, carService, new CurrentUserResolver()),
                new CarResourceAccess(carService, reservationService));
    }

    @Test
    void testPriceInsightRejectsExcludeCarFromOtherModel() {
        // 1.Arrange
        final long brandId = 1L;
        final long modelId = 10L;
        final long excludeCarId = 55L;
        stubModel(modelId);
        final Car car = Mockito.mock(Car.class);
        final CarModel otherModel = Mockito.mock(CarModel.class);
        Mockito.when(otherModel.getId()).thenReturn(99L);
        Mockito.when(car.getStatus()).thenReturn(Car.Status.ACTIVE);
        Mockito.when(car.getOwner()).thenReturn(User.identities(7L, "owner@example.com", "Owner", "User"));
        Mockito.when(car.getCarModel()).thenReturn(Optional.of(otherModel));
        Mockito.when(carService.getCarById(excludeCarId)).thenReturn(Optional.of(car));

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> support.priceInsightResponse(modelId, excludeCarId, null, null));
    }

    @Test
    void testPriceInsightHidesACarTheViewerCannotRead() {
        // 1.Arrange: a paused car of this very model, asked for anonymously
        final long modelId = 10L;
        final long excludeCarId = 55L;
        stubModel(modelId);
        final Car car = Mockito.mock(Car.class);
        Mockito.when(car.getStatus()).thenReturn(Car.Status.PAUSED);
        Mockito.when(carService.getCarById(excludeCarId)).thenReturn(Optional.of(car));

        // 2.Act / 3.Assert: the same 404 as a car that does not exist
        Assertions.assertThrows(CarNotFoundException.class,
                () -> support.priceInsightResponse(modelId, excludeCarId, null, null));
    }

    @Test
    void testPriceInsightNoContentWhenExcludeCarMissing() {
        // 1.Arrange
        final long brandId = 1L;
        final long modelId = 10L;
        stubModel(modelId);

        // 2.Act
        final Response response = support.priceInsightResponse(modelId, null, null, null);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testRejectModelForBrandReturnsNoContent() {
        // 1.Arrange
        final long brandId = 1L;
        final long modelId = 10L;
        stubModel(modelId);

        // 2.Act
        final Response response = support.rejectModelById(modelId, 1L);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    private void stubModel(final long modelId) {
        Mockito.when(carModelService.findById(modelId)).thenReturn(Optional.of(Mockito.mock(CarModel.class)));
    }

    @Test
    void testListModelsRejectsAUrnThatIsNotABrand() {
        // 1.Arrange: a car URN where a brand URN is expected

        // 2.Act / 3.Assert
        Assertions.assertThrows(BadRequestException.class, () -> support.listModels(
                "http://localhost/paw-2026a-08/api/cars/3", null, PaginationParams.resolve(1, null, 10, 10), null));
    }

    @Test
    void testListModelsHidesThePendingBrandOfTheFilterFromNonAdmins() {
        // 1.Arrange: the brand exists but is pending, and nobody is signed in
        SecurityContextHolder.clearContext();
        Mockito.when(carBrandService.findById(3L))
                .thenReturn(Optional.of(CarBrand.builder().id(3L).name("Fiat").validated(false).build()));

        // 2.Act / 3.Assert: the same 404 as a brand that does not exist
        Assertions.assertThrows(CarBrandNotFoundException.class, () -> support.listModels(
                "http://localhost/paw-2026a-08/api/brands/3", null, PaginationParams.resolve(1, null, 10, 10), null));
    }

    @Test
    void testCreateModelRequiresTheBrandUrn() {
        // 1.Arrange
        final ModelCreateForm form = new ModelCreateForm();
        form.setName("Cronos");
        form.setType("sedan");

        // 2.Act / 3.Assert
        Assertions.assertThrows(BadRequestException.class, () -> support.createModel(form, null));
    }
}
