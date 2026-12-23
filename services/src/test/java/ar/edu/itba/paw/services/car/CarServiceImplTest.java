package ar.edu.itba.paw.services.car;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.car.DuplicatePlateException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarPatchCommand;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.persistence.car.CarDao;

/**
 * Not tested here: {@code deactivateAllCarsOfOwner}. Its only effect is {@code CarDao.setCarStatus} on each
 * car it locks, which a test with a mocked DAO could only see through interaction checks, not used in this
 * project. The DAO reads it relies on are tested in {@code CarJpaDaoTest}.
 */
public class CarServiceImplTest extends CarServiceImplTestSupport {

    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String UNIQUE_VIOLATION = "23505";

    @Test
    public void testGetCarByIdWhenCarExists(){
        // 1.Arrange
        final long carId = 100L;
        final long ownerId = 200L;
        final String plate = "plateTest";
        final Car.Powertrain powertrain = Car.Powertrain.DIESEL;
        final Car.Transmission transmission = Car.Transmission.AUTOMATIC;
        final Car car = Car.builder()
                .id(carId)
                .owner(User.identities(ownerId, "o@test.com", "O", "O"))
                .plate(plate)
                .powertrain(powertrain)
                .transmission(transmission)
                .build();
        Mockito.when(carDao.getCarById(carId)).thenReturn(Optional.of(car));

        // 2.Act
        final Optional<Car> result = carService.getCarById(carId);

        // 3.Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertEquals(car, result.get());
    }

    @Test
    public void testGetCarByIdWhenCarDoesNotExist(){
        // 1.Arrange
        final long carId = 101L;
        Mockito.when(carDao.getCarById(carId)).thenReturn(Optional.empty());

        // 2.Act
        final Optional<Car> result = carService.getCarById(carId);

        // 3.Assert
        Assertions.assertTrue(result.isEmpty());
    }

    @Test
    public void testPatchCarDoesNotFindAModelDeletedWhileItWasBeingChosen() {
        // 1.Arrange
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(activeCarOwnedBy(2L)));
        Mockito.when(carModelService.findById(7L)).thenReturn(Optional.of(catalogModel(7L)));
        Mockito.doThrow(integrityViolation(FOREIGN_KEY_VIOLATION)).when(carDao).updateModel(1L, 7L);
        final CarPatchCommand patch = CarPatchCommand.builder().modelId(7L).build();

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarModelNotFoundException.class, () -> carService.patchCar(1L, patch, 2L));
    }

    @Test
    public void testPatchCarKeepsAnyOtherViolationOfTheModelItChooses() {
        // 1.Arrange
        final DataIntegrityViolationException violation = integrityViolation(UNIQUE_VIOLATION);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(activeCarOwnedBy(2L)));
        Mockito.when(carModelService.findById(7L)).thenReturn(Optional.of(catalogModel(7L)));
        Mockito.doThrow(violation).when(carDao).updateModel(1L, 7L);
        final CarPatchCommand patch = CarPatchCommand.builder().modelId(7L).build();

        // 2.Act
        final DataIntegrityViolationException thrown = Assertions.assertThrows(
                DataIntegrityViolationException.class, () -> carService.patchCar(1L, patch, 2L));

        // 3.Assert
        Assertions.assertSame(violation, thrown);
    }

    @Test
    public void testPublishCarDoesNotFindAModelDeletedMeanwhile() {
        // 1.Arrange
        givenTheInsertFailsWith(integrityViolation(FOREIGN_KEY_VIOLATION));

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarModelNotFoundException.class, this::publishWithAPhoto);
    }

    @Test
    public void testPublishCarDoesNotFindAModelDeletedJustBeforeTheInsert() {
        // 1.Arrange
        givenTheInsertFailsWith(new EmptyResultDataAccessException(1));

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarModelNotFoundException.class, this::publishWithAPhoto);
    }

    @Test
    public void testPublishCarRejectsAPlateTakenMeanwhile() {
        // 1.Arrange
        givenTheInsertFailsWith(integrityViolation(UNIQUE_VIOLATION));

        // 2.Act / 3.Assert
        Assertions.assertThrows(DuplicatePlateException.class, this::publishWithAPhoto);
    }

    private void givenTheInsertFailsWith(final DataAccessException failure) {
        Mockito.when(userService.getUserByIdForUpdate(2L))
                .thenReturn(Optional.of(User.identities(2L, "o@test.com", "O", "O")));
        Mockito.when(carGalleryMediaService.countNonEmptyGalleryUploads(PHOTOS)).thenReturn(1);
        Mockito.when(carGalleryMediaService.hasNonEmptyImageUpload(PHOTOS)).thenReturn(true);
        Mockito.when(carDao.createCar(
                2L, "ABC123", 7L, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL)).thenThrow(failure);
    }

    private void publishWithAPhoto() {
        carService.publishCar(2L, "ABC123", 7L, 2020, Car.Powertrain.GASOLINE, Car.Transmission.MANUAL, null,
                PHOTOS, null, null, null);
    }

    private static DataIntegrityViolationException integrityViolation(final String sqlState) {
        return new DataIntegrityViolationException(
                "violation", new RuntimeException(new SQLException("violation", sqlState)));
    }

    @Test
    public void testPatchCarKeepsTheModelOfACarThatHasOne() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        final CarModel current = catalogModel(7L);
        car.setCarModel(current);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        final CarPatchCommand patch = CarPatchCommand.builder().modelId(8L).build();

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class, () -> carService.patchCar(1L, patch, 2L));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_MODEL_ALREADY_SET, thrown.getMessageCode());
        Assertions.assertEquals(Optional.of(current), car.getCarModel());
    }

    @Test
    public void testPatchCarRejectsAnUnknownModel() {
        // 1.Arrange
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(activeCarOwnedBy(2L)));
        Mockito.when(carModelService.findById(7L)).thenReturn(Optional.empty());
        final CarPatchCommand patch = CarPatchCommand.builder().modelId(7L).build();

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarModelNotFoundException.class, () -> carService.patchCar(1L, patch, 2L));
    }

    @Test
    public void testPatchCarRejectsTheModelABlockedOwnerChooses() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.doThrow(new CarValidationException(MessageKeys.CAR_MUTATION_OWNER_BLOCKED))
                .when(carListingPolicyService).requireOwnerNotBlocked(2L);
        final CarPatchCommand patch = CarPatchCommand.builder().modelId(7L).build();

        // 2.Act
        final CarValidationException thrown = Assertions.assertThrows(
                CarValidationException.class, () -> carService.patchCar(1L, patch, 2L));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_MUTATION_OWNER_BLOCKED, thrown.getMessageCode());
        Assertions.assertTrue(car.getCarModel().isEmpty());
    }

    private static CarModel catalogModel(final long id) {
        return CarModel.builder().id(id).name("Cronos").type(Car.Type.SEDAN).validated(true)
                .brand(CarBrand.builder().id(3L).name("Fiat").validated(true).build()).build();
    }

    @Test
    public void testPatchCarRejectsAMinimumBelowOne() {
        // 1.Arrange
        final CarPatchCommand patch = CarPatchCommand.builder().minimumRentalDays(0).build();

        // 2.Act
        final CarValidationException thrown =
                Assertions.assertThrows(CarValidationException.class, () -> carService.patchCar(1L, patch, 2L));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_MIN_RENTAL_DAYS_INVALID, thrown.getMessageCode());
    }

    @Test
    public void testPatchCarRejectsAMinimumRaisedAboveAPeriodStillOffered() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.doThrow(new CarValidationException(MessageKeys.CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD))
                .when(carAvailabilityService).requireMinimumFitsPeriods(1L, 5);
        final CarPatchCommand patch = CarPatchCommand.builder().minimumRentalDays(5).build();

        // 2.Act
        final CarValidationException thrown =
                Assertions.assertThrows(CarValidationException.class, () -> carService.patchCar(1L, patch, 2L));

        // 3.Assert
        Assertions.assertEquals(MessageKeys.CAR_MIN_RENTAL_DAYS_EXCEEDS_PERIOD, thrown.getMessageCode());
    }

    @Test
    public void testPatchCarLetsAnAdminEditAnotherOwnersDescription() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        final CarPatchCommand patch = CarPatchCommand.builder().description("  Moderated  ").build();

        // 2.Act
        carService.patchCar(1L, patch, 9L);

        // 3.Assert
        Assertions.assertEquals(Optional.of("Moderated"), car.getDescription());
    }

    @Test
    public void testPatchCarReturnsTheCarItPatchedWithItsCover() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(carPictureService.findCoverPictureIdsByCarIds(List.of(1L))).thenReturn(Map.of(1L, 9L));

        // 2.Act
        final CarWithCover patched =
                carService.patchCar(1L, CarPatchCommand.builder().description("Updated").build(), 2L);

        // 3.Assert
        Assertions.assertEquals(new CarWithCover(car, 9L), patched);
    }

    @Test
    public void testPatchCarReadsTheCarAfterTakingItsLock() {
        // 1.Arrange: the lock refreshes the row, so a car read before it would be the stale one
        final Car stale = activeCarOwnedBy(2L);
        final Car refreshed = activeCarOwnedBy(2L);
        final AtomicBoolean locked = new AtomicBoolean();
        Mockito.doAnswer(invocation -> {
            locked.set(true);
            return null;
        }).when(carDao).lockForReservationWrite(1L);
        Mockito.when(carDao.getCarById(1L)).thenAnswer(
                invocation -> Optional.of(locked.get() ? refreshed : stale));
        final CarPatchCommand patch = CarPatchCommand.builder().description("Updated").build();

        // 2.Act
        carService.patchCar(1L, patch, 2L);

        // 3.Assert
        Assertions.assertEquals(Optional.of("Updated"), refreshed.getDescription());
        Assertions.assertEquals(Optional.of("Original"), stale.getDescription());
    }

    @Test
    public void testUploadInsuranceActivatesTheCarWithTheLockedCopyOfItsOwner() {
        // 1.Arrange: the identity document was committed while this upload waited for the owner's row
        final User refreshedOwner = User.identities(2L, "o@test.com", "O", "O");
        final Car car = carWithInsurance(70L, Car.Status.LACK_DOC);
        Mockito.when(userService.getUserByIdForUpdate(2L)).thenReturn(Optional.of(refreshedOwner));
        Mockito.when(carListingPolicyService.findMissingActivationRequirement(car, refreshedOwner))
                .thenAnswer(invocation -> invocation.getArgument(1) == refreshedOwner
                        ? Optional.empty()
                        : Optional.of(CarActivationRequirement.IDENTITY));
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(car));
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(storedFileService.create(2L, "policy.pdf", "application/pdf", PDF)).thenReturn(storedFile(80L));
        Mockito.when(carDao.updateCarStatusIfCurrent(1L, Car.Status.ACTIVE, Car.Status.LACK_DOC))
                .thenAnswer(invocation -> {
                    car.setStatus(Car.Status.ACTIVE);
                    return true;
                });

        // 2.Act
        carService.uploadValidatedCarInsuranceDocument(2L, 1L, "policy.pdf", "application/pdf", PDF);

        // 3.Assert
        Assertions.assertEquals(Car.Status.ACTIVE, car.getStatus());
    }

    @Test
    public void testUploadInsuranceReadsTheCarAfterTakingTheOwnersLock() {
        // 1.Arrange: another upload replaced file 70 with 71 while this one waited for the owner's row
        final Set<Long> storedFiles = new HashSet<>(Set.of(71L));
        final AtomicBoolean ownerLocked = new AtomicBoolean();
        Mockito.when(userService.getUserByIdForUpdate(2L)).thenAnswer(invocation -> {
            ownerLocked.set(true);
            return Optional.of(User.identities(2L, "o@test.com", "O", "O"));
        });
        final Car stale = carWithInsurance(70L, Car.Status.ACTIVE);
        final Car refreshed = carWithInsurance(71L, Car.Status.ACTIVE);
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenAnswer(
                invocation -> Optional.of(ownerLocked.get() ? refreshed : stale));
        Mockito.when(storedFileService.create(2L, "policy.pdf", "application/pdf", PDF)).thenAnswer(invocation -> {
            storedFiles.add(80L);
            return storedFile(80L);
        });
        Mockito.doAnswer(invocation -> {
            storedFiles.remove(invocation.<Long>getArgument(0));
            return null;
        }).when(storedFileService).deleteById(71L);

        // 2.Act
        carService.uploadValidatedCarInsuranceDocument(2L, 1L, "policy.pdf", "application/pdf", PDF);

        // 3.Assert
        Assertions.assertEquals(Set.of(80L), storedFiles);
    }

    @Test
    public void testUploadInsuranceOfACarOfSomeoneElseIsNotFound() {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.ACTIVE);
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(car));

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class, () -> carService.uploadValidatedCarInsuranceDocument(
                9L, 1L, "policy.pdf", "application/pdf", PDF));
    }

    @Test
    public void testClearInsuranceOfAMissingCarIsNotFound() {
        // 1.Arrange
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class, () -> carService.clearCarInsuranceDocument(2L, 1L));
    }

    @Test
    public void testFindInsuranceReturnsTheStoredFile() {
        // 1.Arrange
        final Car car = carWithInsurance(70L, Car.Status.ACTIVE);
        final BinaryContent policy = new BinaryContent(PDF, "application/pdf", "policy.pdf");
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(storedFileService.findContentById(70L)).thenReturn(Optional.of(policy));

        // 2.Act
        final Optional<BinaryContent> found = carService.findCarInsuranceDocument(1L);

        // 3.Assert
        Assertions.assertEquals(Optional.of(policy), found);
    }

    @Test
    public void testFindInsuranceIsEmptyWhenTheCarHasNone() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));

        // 2.Act
        final Optional<BinaryContent> found = carService.findCarInsuranceDocument(1L);

        // 3.Assert
        Assertions.assertEquals(Optional.empty(), found);
    }

    @Test
    public void testFindInsuranceOfAMissingCarIsNotFound() {
        // 1.Arrange
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class, () -> carService.findCarInsuranceDocument(1L));
    }

    @Test
    public void testLockForGalleryWriteFailsWhenTheOwnerCannotBeLocked() {
        // 1.Arrange
        final IllegalStateException lockFailure = new IllegalStateException("lock timeout");
        Mockito.when(userService.getUserByIdForUpdate(2L)).thenThrow(lockFailure);

        // 2.Act
        final IllegalStateException thrown = Assertions.assertThrows(
                IllegalStateException.class, () -> carService.lockForGalleryWrite(2L, 1L));

        // 3.Assert
        Assertions.assertSame(lockFailure, thrown);
    }

    @Test
    public void testPatchCarClearsABlankDescription() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        final CarPatchCommand patch = CarPatchCommand.builder().description("   ").build();

        // 2.Act
        carService.patchCar(1L, patch, 2L);

        // 3.Assert
        Assertions.assertEquals(Optional.empty(), car.getDescription());
    }

    @Test
    public void testPatchCarOfAMissingCarIsNotFound() {
        // 1.Arrange
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.empty());
        final CarPatchCommand patch = CarPatchCommand.builder().description("Anything").build();

        // 2.Act and 3.Assert
        Assertions.assertThrows(CarNotFoundException.class, () -> carService.patchCar(1L, patch, 2L));
    }

    @Test
    public void testPatchCarDescriptionMovesUpdatedAtForward() {
        // 1.Arrange
        final Car car = carLastChangedIn2020(2L);
        final OffsetDateTime lastChange = car.getUpdatedAt();
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));

        // 2.Act
        carService.patchCar(1L, CarPatchCommand.builder().description("New").build(), 2L);

        // 3.Assert
        Assertions.assertTrue(car.getUpdatedAt().isAfter(lastChange));
    }

    @Test
    public void testClearCarModelsReturnsTheCarsOfEachModelWithoutIt() {
        // 1.Arrange
        final Car first = carOfModel(1L, 7L, Car.Status.ACTIVE);
        final Car second = carOfModel(2L, 8L, Car.Status.ACTIVE);
        Mockito.when(carDao.findCarsByModelIds(List.of(7L, 8L))).thenReturn(List.of(first, second));
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(first));
        Mockito.when(carDao.getCarByIdForUpdate(2L)).thenReturn(Optional.of(second));

        // 2.Act
        final Map<Long, List<Car>> cleared = carService.clearCarModels(List.of(7L, 8L));

        // 3.Assert
        Assertions.assertEquals(Map.of(7L, List.of(first), 8L, List.of(second)), cleared);
        Assertions.assertTrue(first.getCarModel().isEmpty());
        Assertions.assertTrue(second.getCarModel().isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
            "ACTIVE, LACK_DOC",
            "UNAVAILABLE, LACK_DOC",
            "LACK_DOC, LACK_DOC",
            "PAUSED, PAUSED",
            "ADMIN_PAUSED, ADMIN_PAUSED",
            "DEACTIVATED, DEACTIVATED"
    })
    public void testClearCarModelsTakesOffTheMarketOnlyWhatWasOnIt(
            final Car.Status current, final Car.Status expected) {
        // 1.Arrange
        final Car car = carOfModel(1L, 7L, current);
        final OffsetDateTime lastChange = car.getUpdatedAt();
        Mockito.when(carDao.findCarsByModelIds(List.of(7L))).thenReturn(List.of(car));
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(car));

        // 2.Act
        carService.clearCarModels(List.of(7L));

        // 3.Assert
        Assertions.assertEquals(expected, car.getStatus());
        Assertions.assertTrue(car.getUpdatedAt().isAfter(lastChange));
    }

    @Test
    public void testClearCarModelsDecidesWithTheCarReadUnderTheLock() {
        // 1.Arrange: the owner paused the first car, and the second one got another model, before the lock
        final Car paused = carOfModel(1L, 7L, Car.Status.PAUSED);
        final Car ofAnotherModel = carOfModel(2L, 9L, Car.Status.ACTIVE);
        Mockito.when(carDao.findCarsByModelIds(List.of(7L))).thenReturn(
                List.of(carOfModel(1L, 7L, Car.Status.ACTIVE), carOfModel(2L, 7L, Car.Status.ACTIVE)));
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(paused));
        Mockito.when(carDao.getCarByIdForUpdate(2L)).thenReturn(Optional.of(ofAnotherModel));

        // 2.Act
        final Map<Long, List<Car>> cleared = carService.clearCarModels(List.of(7L));

        // 3.Assert
        Assertions.assertEquals(Map.of(7L, List.of(paused)), cleared);
        Assertions.assertEquals(Car.Status.PAUSED, paused.getStatus());
        Assertions.assertEquals(Car.Status.ACTIVE, ofAnotherModel.getStatus());
        Assertions.assertTrue(ofAnotherModel.getCarModel().isPresent());
    }

    private static Car carOfModel(final long carId, final long modelId, final Car.Status status) {
        final Car car = Car.builder()
                .id(carId)
                .owner(User.identities(2L, "o@test.com", "O", "O"))
                .plate("ABC" + carId)
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(status)
                .updatedAt(OffsetDateTime.parse("2020-01-01T10:00:00Z"))
                .build();
        car.setCarModel(catalogModel(modelId));
        return car;
    }

    @Test
    public void testMarkModelValidatedMovesUpdatedAtOfEveryCarOfTheModel() {
        // 1.Arrange
        final Car first = carOfModel(1L, 7L, Car.Status.ACTIVE);
        final Car second = carOfModel(2L, 7L, Car.Status.ACTIVE);
        final OffsetDateTime lastChange = first.getUpdatedAt();
        Mockito.when(carDao.findCarsByModelIds(List.of(7L))).thenReturn(List.of(first, second));
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(first));
        Mockito.when(carDao.getCarByIdForUpdate(2L)).thenReturn(Optional.of(second));

        // 2.Act
        final List<Car> cars = carService.markModelValidated(7L);

        // 3.Assert
        Assertions.assertEquals(2, cars.size());
        Assertions.assertTrue(first.getUpdatedAt().isAfter(lastChange));
        Assertions.assertTrue(second.getUpdatedAt().isAfter(lastChange));
    }

    @Test
    public void testMarkModelValidatedReturnsTheCarsReadUnderTheLock() {
        // 1.Arrange: the owner paused the car before the lock
        final Car paused = carOfModel(1L, 7L, Car.Status.PAUSED);
        Mockito.when(carDao.findCarsByModelIds(List.of(7L))).thenReturn(List.of(carOfModel(1L, 7L, Car.Status.ACTIVE)));
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(paused));

        // 2.Act
        final List<Car> cars = carService.markModelValidated(7L);

        // 3.Assert
        Assertions.assertEquals(1, cars.size());
        Assertions.assertSame(paused, cars.get(0));
    }

    @Test
    public void testAnApprovalAlreadyCommittedDoesNotFailWhenACarCannotBeRepublished() {
        // 1.Arrange
        final Car car = carOfModel(1L, 7L, Car.Status.UNAVAILABLE);
        Mockito.when(carDao.findCarsByModelIds(List.of(7L))).thenReturn(List.of(car));
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(car));
        Mockito.when(carExhaustionRowProcessor.republishInNewTransaction(1L, NOW))
                .thenThrow(new IllegalStateException("the owner's row is gone"));
        TransactionSynchronizationManager.initSynchronization();
        try {
            carService.markModelValidated(7L);

            // 2.Act / 3.Assert
            Assertions.assertDoesNotThrow(() -> TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    public void testLockForGalleryWriteMovesUpdatedAtForward() {
        // 1.Arrange
        final Car car = carLastChangedIn2020(2L);
        final OffsetDateTime lastChange = car.getUpdatedAt();
        Mockito.when(userService.getUserByIdForUpdate(2L))
                .thenReturn(Optional.of(User.identities(2L, "o@test.com", "O", "O")));
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenReturn(Optional.of(car));

        // 2.Act
        carService.lockForGalleryWrite(2L, 1L);

        // 3.Assert
        Assertions.assertTrue(car.getUpdatedAt().isAfter(lastChange));
    }

    private static final CarCard CARD =
            CarCard.builder().carId(42L).status(Car.Status.ACTIVE).dayPrice(new BigDecimal("50")).build();

    private static ConsumerCarCardMarketContext marketContextOf(final CarCard card) {
        return ConsumerCarCardMarketContext.fromInsight(
                new CarPriceMarketInsight(BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, 3), card.getDayPrice()).orElseThrow();
    }

    @Test
    public void testTheCardsOfAnOwnerComeWithTheirMarketContextInTheSamePage() {
        // 1. Arrange
        final ConsumerCarCardMarketContext context = marketContextOf(CARD);
        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(2L).build();
        final Page<CarCard> cards = new Page<>(List.of(CARD), 1, 12, 13);
        Mockito.when(carDao.getOwnerCarCards(criteria)).thenReturn(cards);
        Mockito.when(carMarketInsightService.withMarketContext(cards))
                .thenReturn(cards.withContent(List.of(new CarCardWithMarket(CARD, context))));

        // 2. Act
        final Page<CarCardWithMarket> result = carService.getOwnerCarCards(criteria);

        // 3. Assert
        Assertions.assertEquals(List.of(new CarCardWithMarket(CARD, context)), result.getContent());
        Assertions.assertEquals(1, result.getCurrentPage());
        Assertions.assertEquals(13, result.getTotalItems());
    }

    @Test
    public void testGetCarCardReturnsTheCardWithItsMarketContext() {
        // 1. Arrange
        final ConsumerCarCardMarketContext context = marketContextOf(CARD);
        Mockito.when(carDao.findCarCards(List.of(42L))).thenReturn(List.of(CARD));
        Mockito.when(carMarketInsightService.resolveConsumerPriceMarketContexts(List.of(CARD)))
                .thenReturn(Map.of(42L, context));

        // 2. Act
        final CarCardWithMarket result = carService.getCarCard(42L);

        // 3. Assert
        Assertions.assertEquals(new CarCardWithMarket(CARD, context), result);
    }

    @Test
    public void testGetCarCardOfAMissingCarIsNotFound() {
        // 1. Arrange
        Mockito.when(carDao.findCarCards(List.of(42L))).thenReturn(List.of());

        // 2. Act / 3. Assert
        Assertions.assertThrows(CarNotFoundException.class, () -> carService.getCarCard(42L));
    }

    @Test
    public void testTheAdminCatalogPairsEachCarWithItsCover() {
        // 1. Arrange
        final Car withPhoto = ownedCar(5L, 1L);
        final Car withoutPhoto = ownedCar(6L, 1L);
        Mockito.when(carDao.findAllCarsPaginated(List.of(), 1, 2))
                .thenReturn(new Page<>(List.of(withPhoto, withoutPhoto), 1, 2, 9));
        Mockito.when(carPictureService.findCoverPictureIdsByCarIds(List.of(5L, 6L))).thenReturn(Map.of(5L, 90L));

        // 2. Act
        final Page<CarWithCover> result = carService.findAllCarsPaginated(List.of(), 1, 2);

        // 3. Assert
        Assertions.assertEquals(
                List.of(new CarWithCover(withPhoto, 90L), new CarWithCover(withoutPhoto, null)), result.getContent());
        Assertions.assertEquals(9, result.getTotalItems());
    }

    @Test
    public void testTheCardsOfTheAdminCatalogKeepThePageOfTheCars() {
        // 1. Arrange
        final Page<Car> cars = new Page<>(List.of(ownedCar(42L, 1L)), 1, 2, 3);
        Mockito.when(carDao.findAllCarsPaginated(List.of(), 1, 2)).thenReturn(cars);
        Mockito.when(carDao.findCarCards(List.of(42L))).thenReturn(List.of(CARD));
        Mockito.when(carMarketInsightService.withMarketContext(ArgumentMatchers.argThat(
                page -> page != null && page.getContent().equals(List.of(CARD)) && page.getTotalItems() == 3)))
                .thenReturn(cars.withContent(List.of(new CarCardWithMarket(CARD, null))));

        // 2. Act
        final Page<CarCardWithMarket> result = carService.findAllCarCardsPaginated(List.of(), 1, 2);

        // 3. Assert
        Assertions.assertEquals(List.of(new CarCardWithMarket(CARD, null)), result.getContent());
        Assertions.assertEquals(1, result.getCurrentPage());
        Assertions.assertEquals(3, result.getTotalItems());
    }

    @Test
    public void testAUserWithACarOfTheModelOwnsOne() {
        // 1. Arrange
        Mockito.when(carDao.existsByOwnerAndModel(5L, 7L)).thenReturn(true);

        // 2. Act
        final boolean owns = carService.ownsCarOfModel(5L, 7L);

        // 3. Assert
        Assertions.assertTrue(owns);
    }

    @Test
    public void testAUserWithoutCarsOfTheBrandDoesNotOwnOne() {
        // 1. Arrange
        Mockito.when(carDao.existsByOwnerAndBrand(5L, 3L)).thenReturn(false);

        // 2. Act
        final boolean owns = carService.ownsCarOfBrand(5L, 3L);

        // 3. Assert
        Assertions.assertFalse(owns);
    }
}
