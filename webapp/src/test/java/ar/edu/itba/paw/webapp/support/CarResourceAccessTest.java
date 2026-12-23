package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

@ExtendWith(MockitoExtension.class)
class CarResourceAccessTest {

    @Mock
    private CarService carService;

    @Mock
    private ReservationService reservationService;

    @Mock
    private ReservationAvailabilityService reservationAvailabilityService;

    private CarResourceAccess access;
    private RydenUserDetails ownerViewer;
    private RydenUserDetails otherViewer;
    private RydenUserDetails riderViewer;

    @BeforeEach
    void setUp() {
        access = new CarResourceAccess(carService, reservationService, reservationAvailabilityService);
        ownerViewer = viewer(10L);
        otherViewer = viewer(20L);
        riderViewer = viewer(30L);
    }

    @Test
    void testActiveCarIsPubliclyReadable() {
        // 1.Arrange
        final Car car = car(Car.Status.ACTIVE);

        // 2.Act
        final boolean publiclyReadable = access.isPubliclyReadable(car);
        final boolean anonymousCanView = access.canViewCar(car, null);

        // 3.Assert
        assertTrue(publiclyReadable);
        assertTrue(anonymousCanView);
    }

    @Test
    void testDeactivatedCarVisibleOnlyToOwner() {
        // 1.Arrange
        final Car car = car(Car.Status.DEACTIVATED);
        when(reservationService.existsRiderReservationForCar(20L, 5L)).thenReturn(false);

        // 2.Act
        final boolean publiclyReadable = access.isPubliclyReadable(car);
        final boolean ownerCanView = access.canViewCar(car, ownerViewer);
        final boolean otherCanView = access.canViewCar(car, otherViewer);
        final boolean anonymousCanView = access.canViewCar(car, null);

        // 3.Assert
        assertFalse(publiclyReadable);
        assertTrue(ownerCanView);
        assertFalse(otherCanView);
        assertFalse(anonymousCanView);
    }

    @Test
    void testDeactivatedCarVisibleToRiderWithReservation() {
        // 1.Arrange
        final Car car = car(Car.Status.DEACTIVATED);
        when(reservationService.existsRiderReservationForCar(30L, 5L)).thenReturn(true);

        // 2.Act
        final boolean riderCanView = access.canViewCar(car, riderViewer);

        // 3.Assert
        assertTrue(riderCanView);
    }

    @Test
    void testDeactivatedCarHiddenFromStrangerWithoutReservation() {
        // 1.Arrange
        final Car car = car(Car.Status.PAUSED);
        when(reservationService.existsRiderReservationForCar(20L, 5L)).thenReturn(false);

        // 2.Act
        final boolean strangerCanView = access.canViewCar(car, otherViewer);

        // 3.Assert
        assertFalse(strangerCanView);
    }

    @Test
    void testRequireViewableCarReturnsCarForOwner() {
        // 1.Arrange
        final Car car = car(Car.Status.DEACTIVATED);
        when(carService.getCarById(5L)).thenReturn(Optional.of(car));

        // 2.Act
        final Car viewable = access.requireViewableCar(5L, ownerViewer);

        // 3.Assert
        assertSame(car, viewable);
    }

    @Test
    void testRequireViewableCarThrowsWhenCarMissing() {
        // 1.Arrange
        when(carService.getCarById(5L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        assertThrows(CarNotFoundException.class, () -> access.requireViewableCar(5L, ownerViewer));
    }

    @Test
    void testRequireViewableCarThrowsWhenViewerCannotRead() {
        // 1.Arrange
        final Car car = car(Car.Status.DEACTIVATED);
        when(carService.getCarById(5L)).thenReturn(Optional.of(car));
        when(reservationService.existsRiderReservationForCar(20L, 5L)).thenReturn(false);

        // 2.Act / 3.Assert
        assertThrows(CarNotFoundException.class, () -> access.requireViewableCar(5L, otherViewer));
    }

    @Test
    void testTheOwnerGateDeniesAnotherUserWhoSeesTheCar() {
        // 1.Arrange
        final Car car = car(Car.Status.ACTIVE);
        when(carService.getCarById(5L)).thenReturn(Optional.of(car));

        // 2.Act / 3.Assert
        assertTrue(access.isOwnerById(5L, ownerViewer));
        assertFalse(access.isOwnerById(5L, otherViewer));
        assertFalse(access.isOwnerOrAdminById(5L, otherViewer));
    }

    @Test
    void testTheOwnerGateHidesACarTheUserCannotSee() {
        // 1.Arrange
        final Car car = car(Car.Status.PAUSED);
        when(carService.getCarById(5L)).thenReturn(Optional.of(car));
        when(reservationService.existsRiderReservationForCar(20L, 5L)).thenReturn(false);

        // 2.Act / 3.Assert
        assertThrows(CarNotFoundException.class, () -> access.isOwnerById(5L, otherViewer));
        assertThrows(CarNotFoundException.class, () -> access.isOwnerOrAdminById(5L, otherViewer));
    }

    @Test
    void testTheOwnerGateOfAMissingCarIsNotFound() {
        // 1.Arrange
        when(carService.getCarById(5L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        assertThrows(CarNotFoundException.class, () -> access.isOwnerById(5L, ownerViewer));
    }

    @Test
    void testAStatusFilterWithoutOwnerIsTheAdminCatalog() {
        // 1.Arrange / 2.Act / 3.Assert
        assertFalse(access.canListCars(null, null, null, List.of("paused"), viewer(20L)));
    }

    @Test
    void testAStatusFilterOnSomeoneElsesCarsIsDenied() {
        // 1.Arrange / 2.Act / 3.Assert — the owner may, anyone else may not
        assertTrue(access.canListCars("/users/20", null, null, List.of("paused"), viewer(20L)));
        assertFalse(access.canListCars("/users/20", null, null, List.of("paused"), viewer(30L)));
        assertTrue(access.canListCars("/users/20", null, null, List.of(), null));
    }

    @Test
    void testFavoritesArePrivateToTheirUser() {
        // 1.Arrange / 2.Act / 3.Assert
        assertTrue(access.canListCars(null, null, "/users/20", List.of(), viewer(20L)));
        assertFalse(access.canListCars(null, null, "/users/20", List.of(), viewer(30L)));
        assertFalse(access.canListCars(null, null, "/users/20", List.of(), null));
    }

    @Test
    void testPublicBrowseAndSimilarCarsAreOpen() {
        // 1.Arrange / 2.Act / 3.Assert
        assertTrue(access.canListCars(null, null, null, List.of(), null));
        assertTrue(access.canListCars(null, "/cars/5", null, List.of(), null));
    }

    private static RydenUserDetails viewer(final long userId) {
        return RydenUserDetails.builder().userId(userId).email("u@example.com").authorities(List.of()).build();
    }

    private static Car car(final Car.Status status) {
        return Car.builder()
                .id(5L)
                .owner(User.identities(10L, "owner@example.com", "Owner", "User"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(status)
                .build();
    }
}
