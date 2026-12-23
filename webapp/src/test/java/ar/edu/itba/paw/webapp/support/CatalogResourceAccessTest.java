package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

@ExtendWith(MockitoExtension.class)
class CatalogResourceAccessTest {

    @Mock
    private CarBrandService carBrandService;
    @Mock
    private CarModelService carModelService;
    @Mock
    private CarService carService;

    private CatalogResourceAccess access;

    @BeforeEach
    void setUp() {
        access = new CatalogResourceAccess(
                carBrandService, carModelService, carService, new CurrentUserResolver());
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static void signInAsAdmin() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", null, List.of(new SimpleGrantedAuthority(UserRole.ADMIN.springAuthorityName()))));
    }

    private static void signInAsUser(final long userId) {
        final RydenUserDetails user = RydenUserDetails.builder()
                .userId(userId).email("u@example.com").authorities(List.of()).build();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    private void stubModel(final long id, final boolean validated) {
        Mockito.when(carModelService.findById(id))
                .thenReturn(Optional.of(CarModel.builder()
                        .id(id).brand(CarBrand.builder().id(3L).name("Fiat").validated(validated).build())
                        .name("Cronos").type(Car.Type.SEDAN).validated(validated)
                        .build()));
    }

    private void stubBrand(final long id, final boolean validated) {
        Mockito.when(carBrandService.findById(id))
                .thenReturn(Optional.of(CarBrand.builder().id(id).name("Fiat").validated(validated).build()));
    }

    @Test
    void testCanViewModelByIdHidesAPendingModelFromAnonymousCallers() {
        // 1. Arrange
        stubModel(5L, false);

        // 2. Act / 3. Assert — same 404 as a missing model
        Assertions.assertThrows(CarModelNotFoundException.class, () -> access.canViewModelById(3L, 5L));
    }

    @Test
    void testCanViewModelByIdLetsAModelOfAnotherBrandReachTheResource() {
        // 1. Arrange — a pending model of brand 3, which the resource does not find under brand 4
        stubModel(5L, false);

        // 2. Act
        final boolean allowed = access.canViewModelById(4L, 5L);

        // 3. Assert
        Assertions.assertTrue(allowed);
    }

    @Test
    void testCanViewModelByIdShowsAPendingModelToAdmins() {
        // 1. Arrange
        stubModel(5L, false);
        signInAsAdmin();

        // 2. Act
        final boolean allowed = access.canViewModelById(3L, 5L);

        // 3. Assert
        Assertions.assertTrue(allowed);
    }

    @Test
    void testCanViewModelByIdShowsAValidatedModelToEveryone() {
        // 1. Arrange
        stubModel(5L, true);

        // 2. Act
        final boolean allowed = access.canViewModelById(3L, 5L);

        // 3. Assert
        Assertions.assertTrue(allowed);
    }

    @Test
    void testCanViewModelByIdLetsAMissingModelReachTheResource() {
        // 1. Arrange — the resource's own lookup answers the 404
        Mockito.when(carModelService.findById(5L)).thenReturn(Optional.empty());

        // 2. Act
        final boolean allowed = access.canViewModelById(3L, 5L);

        // 3. Assert
        Assertions.assertTrue(allowed);
    }

    @Test
    void testCanViewBrandByIdHidesAPendingBrandFromAnonymousCallers() {
        // 1. Arrange
        stubBrand(3L, false);

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarBrandNotFoundException.class, () -> access.canViewBrandById(3L));
    }

    @Test
    void testRequireViewableBrandHidesAPendingBrandFromAnonymousCallers() {
        // 1. Arrange
        stubBrand(3L, false);

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarBrandNotFoundException.class, () -> access.requireViewableBrand(3L));
    }

    @Test
    void testRequireViewableBrandRejectsAMissingBrand() {
        // 1. Arrange
        Mockito.when(carBrandService.findById(3L)).thenReturn(Optional.empty());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarBrandNotFoundException.class, () -> access.requireViewableBrand(3L));
    }

    @Test
    void testCanViewModelByIdShowsAPendingModelToTheOwnerOfACarOfIt() {
        // 1. Arrange
        stubModel(5L, false);
        signInAsUser(10L);
        Mockito.when(carService.ownsCarOfModel(10L, 5L)).thenReturn(true);

        // 2. Act
        final boolean allowed = access.canViewModelById(3L, 5L);

        // 3. Assert
        Assertions.assertTrue(allowed);
    }

    @Test
    void testCanViewModelByIdHidesAPendingModelFromAUserWithoutACarOfIt() {
        // 1. Arrange
        stubModel(5L, false);
        signInAsUser(10L);
        Mockito.when(carService.ownsCarOfModel(10L, 5L)).thenReturn(false);

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarModelNotFoundException.class, () -> access.canViewModelById(3L, 5L));
    }

    @Test
    void testRequireViewableBrandShowsAPendingBrandToTheOwnerOfACarOfIt() {
        // 1. Arrange
        stubBrand(3L, false);
        signInAsUser(10L);
        Mockito.when(carService.ownsCarOfBrand(10L, 3L)).thenReturn(true);

        // 2. Act
        final CarBrand brand = access.requireViewableBrand(3L);

        // 3. Assert
        Assertions.assertEquals(3L, brand.getId());
    }

    @Test
    void testCanViewBrandByIdHidesAPendingBrandFromAUserWithoutACarOfIt() {
        // 1. Arrange
        stubBrand(3L, false);
        signInAsUser(10L);
        Mockito.when(carService.ownsCarOfBrand(10L, 3L)).thenReturn(false);

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarBrandNotFoundException.class, () -> access.canViewBrandById(3L));
    }
}
