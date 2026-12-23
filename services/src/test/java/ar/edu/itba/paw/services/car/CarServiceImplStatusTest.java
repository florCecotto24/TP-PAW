package ar.edu.itba.paw.services.car;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarHasActiveReservationsException;
import ar.edu.itba.paw.exception.car.CarLastPictureException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.dto.car.CarPatchCommand;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.models.security.UserRole;

/** Every change of status of a car: pauses, resumes, deactivation and what a missing requirement does to it. */
public class CarServiceImplStatusTest extends CarServiceImplTestSupport {

    @Test
    public void testToggleCarStatusFromPausedToActiveThrowsWhenOwnerIsBlocked() {
        // 1.Arrange
        final long ownerId = 42L;
        final long carId = 99L;
        final User blockedOwner = User.builder()
                .id(ownerId)
                .email("o@test.com")
                .forename("O")
                .surname("O")
                .cbu("0000000000000000000000")
                .blockReason(UserBlockReason.ADMIN)
                .build();
        blockedOwner.setIdentityFile(StoredFile.identified(
                5L, blockedOwner, "dni.pdf", "application/pdf", new byte[]{1}, null));
        final Car pausedCar = Car.builder()
                .id(carId)
                .owner(blockedOwner)
                .plate("AA000AA")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.PAUSED)
                .build();
        pausedCar.setInsuranceFile(StoredFile.identified(
                7L, blockedOwner, "policy.pdf", "application/pdf", new byte[]{1}, null));
        Mockito.when(carDao.getCarById(carId)).thenReturn(Optional.of(pausedCar));

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class,
                () -> carService.toggleCarStatus(ownerId, carId));

        // 3.Assert
        Assertions.assertEquals(
                MessageKeys.CAR_ACTIVATE_OWNER_BLOCKED,
                thrown.getMessageCode());
    }

    @Test
    public void testToggleCarStatusFromActiveToPausedSucceedsRegardlessOfBlocked() {
        // 1.Arrange
        // Pausing an active listing has no blocked-owner check; only ACTIVE→PAUSED.
        final long ownerId = 42L;
        final long carId = 99L;
        final User blockedOwner = User.builder()
                .id(ownerId)
                .email("o@test.com")
                .forename("O")
                .surname("O")
                .blockReason(UserBlockReason.ADMIN)
                .build();
        final Car activeCar = Car.builder()
                .id(carId)
                .owner(blockedOwner)
                .plate("AA000AA")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .build();
        Mockito.when(carDao.getCarById(carId)).thenReturn(Optional.of(activeCar));

        // 2.Act
        final Car.Status next = carService.toggleCarStatus(ownerId, carId);

        // 3.Assert
        Assertions.assertEquals(Car.Status.PAUSED, next);
    }

    @ParameterizedTest
    @EnumSource(CarActivationRequirement.class)
    public void testReleaseAdminCarPauseSetsLackDocWhenARequirementIsMissing(final CarActivationRequirement missing) {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.ADMIN_PAUSED);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.of(missing));

        // 2.Act
        carService.releaseAdminCarPause(1L);

        // 3.Assert
        Assertions.assertEquals(Car.Status.LACK_DOC, car.getStatus());
    }

    @Test
    public void testReleaseAdminCarPauseSetsActiveWhenDocumentationComplete() {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.ADMIN_PAUSED);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.empty());

        // 2.Act
        carService.releaseAdminCarPause(1L);

        // 3.Assert
        Assertions.assertEquals(Car.Status.ACTIVE, car.getStatus());
    }

    @ParameterizedTest
    @EnumSource(value = Car.Status.class, names = {"PAUSED", "UNAVAILABLE"})
    public void testReleaseAdminCarPauseGivesBackTheStatusTheAdminInterrupted(final Car.Status interrupted) {
        // 1.Arrange
        final Car car = carWithInsurance(70L, interrupted);
        car.pauseByAdmin();
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));

        // 2.Act
        carService.releaseAdminCarPause(1L);

        // 3.Assert
        Assertions.assertEquals(interrupted, car.getStatus());
        Assertions.assertEquals(Optional.empty(), car.getStatusBeforeAdminPause());
    }

    @ParameterizedTest
    @EnumSource(value = Car.Status.class, names = {"ACTIVE", "UNAVAILABLE", "LACK_DOC"})
    public void testReleaseAdminCarPauseOfACarThatLostItsModelMeanwhileSetsLackDoc(final Car.Status interrupted) {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(interrupted);
        car.pauseByAdmin();
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.of(CarActivationRequirement.MODEL));

        // 2.Act
        carService.releaseAdminCarPause(1L);

        // 3.Assert
        Assertions.assertEquals(Car.Status.LACK_DOC, car.getStatus());
    }

    @Test
    public void testReleaseAdminCarPauseOfACarWhoseDocumentsWereCompletedMeanwhileSetsActive() {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.LACK_DOC);
        car.pauseByAdmin();
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.empty());

        // 2.Act
        carService.releaseAdminCarPause(1L);

        // 3.Assert
        Assertions.assertEquals(Car.Status.ACTIVE, car.getStatus());
    }

    @ParameterizedTest
    @CsvSource({
            "CBU, " + MessageKeys.CAR_ACTIVATE_CBU_REQUIRED,
            "IDENTITY, " + MessageKeys.CAR_ACTIVATE_IDENTITY_REQUIRED,
            "INSURANCE, " + MessageKeys.CAR_INSURANCE_INVALID,
            "MODEL, " + MessageKeys.CAR_ACTIVATE_MODEL_REQUIRED
    })
    public void testToggleCarStatusToActiveSaysWhichRequirementIsMissing(
            final CarActivationRequirement missing, final String messageKey) {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.PAUSED);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.of(missing));

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class, () -> carService.toggleCarStatus(2L, 1L));

        // 3.Assert
        Assertions.assertEquals(messageKey, thrown.getMessageCode());
    }

    @Test
    public void testToggleCarStatusDoesNotResumeACarWithoutPhotos() {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.PAUSED);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.of(CarActivationRequirement.PHOTO));

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarLastPictureException.class, () -> carService.toggleCarStatus(2L, 1L));
    }

    @ParameterizedTest
    @CsvSource({"false, ACTIVE", "true, UNAVAILABLE"})
    public void testToggleCarStatusResumesACarAsUnavailableWhenItHasNothingLeftToOffer(
            final boolean exhausted, final Car.Status expected) {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.PAUSED);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.empty());
        Mockito.when(carExhaustionRowProcessor.isExhausted(1L, NOW)).thenReturn(exhausted);

        // 2.Act
        final Car.Status next = carService.toggleCarStatus(2L, 1L);

        // 3.Assert
        Assertions.assertEquals(expected, next);
    }

    /** {@code missing} empty: the car has every requirement. */
    @ParameterizedTest
    @CsvSource({
            "LACK_DOC, , false, ACTIVE",
            "LACK_DOC, PHOTO, false, LACK_DOC",
            "LACK_DOC, , true, LACK_DOC",
            "PAUSED, , false, PAUSED",
            "ADMIN_PAUSED, , false, ADMIN_PAUSED",
            "DEACTIVATED, , false, DEACTIVATED"
    })
    public void testActivateIfCompleteOnlyMovesACompleteCarThatLackedSomething(
            final Car.Status current,
            final CarActivationRequirement missing,
            final boolean ownerBlocked,
            final Car.Status expected) {
        // 1.Arrange: lenient, only the condition each case names must decide
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(current);
        if (ownerBlocked) {
            car.getOwner().block(UserBlockReason.ADMIN);
        }
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.lenient().when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.ofNullable(missing));
        Mockito.lenient().when(carDao.updateCarStatusIfCurrent(1L, Car.Status.ACTIVE, Car.Status.LACK_DOC))
                .thenAnswer(invocation -> {
                    car.setStatus(Car.Status.ACTIVE);
                    return true;
                });

        // 2.Act
        carService.activateIfComplete(1L);

        // 3.Assert
        Assertions.assertEquals(expected, car.getStatus());
    }

    @ParameterizedTest
    @EnumSource(value = Car.Status.class, names = {"ACTIVE", "LACK_DOC", "UNAVAILABLE"})
    public void testToggleCarStatusPausesACarThatIsNotPausedYet(final Car.Status current) {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(current);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));

        // 2.Act
        final Car.Status next = carService.toggleCarStatus(2L, 1L);

        // 3.Assert
        Assertions.assertEquals(Car.Status.PAUSED, next);
    }

    @Test
    public void testPatchCarRejectsTheOwnersPauseOfACarAnAdminPaused() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(Car.Status.ADMIN_PAUSED);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(userService.findRolesForUser(2L)).thenReturn(List.of(UserRole.USER));
        final CarPatchCommand patch = CarPatchCommand.builder().status(Car.Status.PAUSED).build();

        // 2.Act and 3.Assert
        Assertions.assertThrows(CarStatusTransitionConflictException.class, () -> carService.patchCar(1L, patch, 2L));
    }

    @Test
    public void testPatchCarRejectsThePauseOfADeactivatedCar() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(Car.Status.DEACTIVATED);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        final CarPatchCommand patch = CarPatchCommand.builder().status(Car.Status.PAUSED).build();

        // 2.Act and 3.Assert
        Assertions.assertThrows(CarStatusTransitionConflictException.class, () -> carService.patchCar(1L, patch, 2L));
    }

    @ParameterizedTest
    @CsvSource({
            "ADMIN, " + MessageKeys.CAR_STATUS_TRANSITION_FORBIDDEN,
            "USER, " + MessageKeys.CAR_NOT_FOUND
    })
    public void testPatchCarRejectsAPauseByWhoIsNotTheOwner(final UserRole role, final String messageKey) {
        // 1.Arrange
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(activeCarOwnedBy(2L)));
        Mockito.when(userService.findRolesForUser(9L)).thenReturn(List.of(role));
        final CarPatchCommand patch = CarPatchCommand.builder().status(Car.Status.PAUSED).build();

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class, () -> carService.patchCar(1L, patch, 9L));

        // 3.Assert
        Assertions.assertEquals(messageKey, thrown.getMessageCode());
    }

    @Test
    public void testMarkCarAsAdminPausedMovesUpdatedAtForward() {
        // 1.Arrange
        final long carId = 99L;
        final OffsetDateTime lastChange = OffsetDateTime.parse("2020-01-01T10:00:00Z");
        final Car activeCar = Car.builder()
                .id(carId)
                .owner(User.builder().id(42L).email("o@test.com").forename("O").surname("O").build())
                .plate("AA000AA")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .createdAt(lastChange)
                .updatedAt(lastChange)
                .build();
        Mockito.when(carDao.getCarById(carId)).thenReturn(Optional.of(activeCar));

        // 2.Act
        carService.markCarAsAdminPaused(carId);

        // 3.Assert
        Assertions.assertEquals(Car.Status.ADMIN_PAUSED, activeCar.getStatus());
        Assertions.assertTrue(activeCar.getUpdatedAt().isAfter(lastChange));
    }

    @Test
    public void testMarkCarAsAdminPausedKeepsTheStatusTheCarHad() {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.PAUSED);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));

        // 2.Act
        final boolean paused = carService.markCarAsAdminPaused(1L);

        // 3.Assert
        Assertions.assertTrue(paused);
        Assertions.assertEquals(Car.Status.ADMIN_PAUSED, car.getStatus());
        Assertions.assertEquals(Optional.of(Car.Status.PAUSED), car.getStatusBeforeAdminPause());
    }

    @Test
    public void testMarkCarAsAdminPausedLeavesACarAlreadyPausedByAnAdminAsItWas() {
        // 1.Arrange
        final Car car = carLastChangedIn2020(2L);
        car.setStatus(Car.Status.PAUSED);
        car.pauseByAdmin();
        final OffsetDateTime lastChange = car.getUpdatedAt();
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));

        // 2.Act
        final boolean paused = carService.markCarAsAdminPaused(1L);

        // 3.Assert
        Assertions.assertFalse(paused);
        Assertions.assertEquals(lastChange, car.getUpdatedAt());
        Assertions.assertEquals(Optional.of(Car.Status.PAUSED), car.getStatusBeforeAdminPause());
    }

    @Test
    public void testReleaseAdminCarPauseMovesUpdatedAtForward() {
        // 1.Arrange
        final long carId = 99L;
        final OffsetDateTime lastChange = OffsetDateTime.parse("2020-01-01T10:00:00Z");
        final Car adminPausedCar = Car.builder()
                .id(carId)
                .owner(User.builder().id(42L).email("o@test.com").forename("O").surname("O").build())
                .plate("AA000AA")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ADMIN_PAUSED)
                .createdAt(lastChange)
                .updatedAt(lastChange)
                .build();
        Mockito.when(carDao.getCarById(carId)).thenReturn(Optional.of(adminPausedCar));

        // 2.Act
        carService.releaseAdminCarPause(carId);

        // 3.Assert
        Assertions.assertTrue(adminPausedCar.getUpdatedAt().isAfter(lastChange));
    }

    @Test
    public void testPauseCarsForMissingIdentityReturnsPausedCarIdWhenStatusFlipSucceeds() {
        // 1.Arrange
        final long ownerId = 42L;
        final long carId = 99L;
        final User owner = User.builder()
                .id(ownerId)
                .email("o@test.com")
                .forename("O")
                .surname("Owner")
                .build();
        final Car activeCar = Car.builder()
                .id(carId)
                .owner(owner)
                .plate("AA000AA")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .build();
        Mockito.when(carDao.findCarsByOwnerAndStatuses(
                ownerId, List.of(Car.Status.ACTIVE)))
                .thenReturn(List.of(activeCar));
        Mockito.when(userService.getUserById(ownerId)).thenReturn(Optional.of(owner));
        Mockito.when(userLocaleService.resolveMailLocaleFor(owner)).thenReturn(new Locale("es"));
        Mockito.when(carDao.updateCarStatusIfCurrent(carId, Car.Status.LACK_DOC, Car.Status.ACTIVE))
                .thenReturn(true);

        // 2.Act
        final List<Long> result = carService.pauseCarsForMissingIdentity(ownerId);

        // 3.Assert — contract: the demoted listing ids are returned
        Assertions.assertEquals(List.of(carId), result);
    }

    @Test
    public void testPauseCarsForMissingIdentityReturnsEmptyWhenStatusFlipLosesRace() {
        // 1.Arrange — conditional update reports the car was no longer ACTIVE
        final long ownerId = 42L;
        final long carId = 99L;
        final User owner = User.builder()
                .id(ownerId)
                .email("o@test.com")
                .forename("O")
                .surname("Owner")
                .build();
        final Car activeCar = Car.builder()
                .id(carId)
                .owner(owner)
                .plate("AA000AA")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .build();
        Mockito.when(carDao.findCarsByOwnerAndStatuses(
                ownerId, List.of(Car.Status.ACTIVE)))
                .thenReturn(List.of(activeCar));
        Mockito.when(userService.getUserById(ownerId)).thenReturn(Optional.of(owner));
        Mockito.when(userLocaleService.resolveMailLocaleFor(owner)).thenReturn(new Locale("es"));
        Mockito.when(carDao.updateCarStatusIfCurrent(carId, Car.Status.LACK_DOC, Car.Status.ACTIVE))
                .thenReturn(false);

        // 2.Act
        final List<Long> result = carService.pauseCarsForMissingIdentity(ownerId);

        // 3.Assert — nothing was demoted, so no id is reported
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    public void testPauseCarsForMissingIdentityLeavesPausedUntouched() {
        // 1.Arrange — only ACTIVE is queried; a PAUSED listing is never in the result set
        final long ownerId = 42L;
        Mockito.when(carDao.findCarsByOwnerAndStatuses(ownerId, List.of(Car.Status.ACTIVE)))
                .thenReturn(List.of());

        // 2.Act
        final List<Long> result = carService.pauseCarsForMissingIdentity(ownerId);

        // 3.Assert — no listing demoted
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    public void testDeactivateCarRejectsACarWithActiveReservations() {
        // 1. Arrange — a rider still holds an accepted booking on the car
        Mockito.when(carDao.getCarById(5L)).thenReturn(Optional.of(ownedCar(5L, 1L)));
        Mockito.when(reservationService.findBlockingReservationsByCarId(5L)).thenReturn(List.of(
                new BlockingReservationProjection(90L, 5L, OffsetDateTime.parse("2030-01-01T10:00:00Z"),
                        OffsetDateTime.parse("2030-01-03T10:00:00Z"), Reservation.Status.ACCEPTED)));

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarHasActiveReservationsException.class, () -> carService.deactivateCar(1L, 5L));
    }

    @Test
    public void testDeactivateCarDeactivatesACarWithoutActiveReservations() {
        // 1. Arrange
        Mockito.when(carDao.getCarById(5L)).thenReturn(Optional.of(ownedCar(5L, 1L)));
        Mockito.when(reservationService.findBlockingReservationsByCarId(5L)).thenReturn(List.of());

        // 2. Act / 3. Assert
        Assertions.assertDoesNotThrow(() -> carService.deactivateCar(1L, 5L));
    }

    @Test
    public void testDeactivateCarDoesNotFindACarAlreadyDeactivated() {
        // 1.Arrange
        final Car car = ownedCar(5L, 1L);
        car.setStatus(Car.Status.DEACTIVATED);
        Mockito.when(carDao.getCarById(5L)).thenReturn(Optional.of(car));

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class, () -> carService.deactivateCar(1L, 5L));
    }

    @Test
    public void testDeactivateCarDoesNotFindTheCarOfAnotherOwner() {
        // 1.Arrange
        Mockito.when(carDao.getCarById(5L)).thenReturn(Optional.of(ownedCar(5L, 2L)));

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class, () -> carService.deactivateCar(1L, 5L));
    }

    @Test
    public void testPatchCarRejectsDeactivationByStatus() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(userService.findRolesForUser(2L)).thenReturn(List.of(UserRole.USER));
        final CarPatchCommand patch = CarPatchCommand.builder().status(Car.Status.DEACTIVATED).build();

        // 2.Act and 3.Assert
        Assertions.assertThrows(CarStatusTransitionConflictException.class, () -> carService.patchCar(1L, patch, 2L));
    }
}
