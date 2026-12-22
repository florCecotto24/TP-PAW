package ar.edu.itba.paw.services.car;


import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ar.edu.itba.paw.dto.GalleryMediaUpload;
import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarHasActiveReservationsException;
import ar.edu.itba.paw.exception.car.CarLastPictureException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.car.DuplicatePlateException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarPatchCommand;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.persistence.car.CarDao;
import ar.edu.itba.paw.persistence.car.CarSearchDao;

import ar.edu.itba.paw.services.email.EmailService;
import ar.edu.itba.paw.services.file.StoredFileService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.services.user.UserLocaleService;
import ar.edu.itba.paw.services.user.UserService;
/**
 * Not tested here: {@code deactivateAllCarsOfOwner}. Its only effect is {@code CarDao.setCarStatus} on each
 * car it locks, which a test with a mocked DAO could only see through interaction checks (banned by
 * {@code testing.md}). The DAO reads it relies on are tested in {@code CarJpaDaoTest}.
 */
@ExtendWith(MockitoExtension.class)
public class CarServiceImplTest {

    private static final byte[] PDF = {0x25, 0x50, 0x44, 0x46, 0x2d};

    private static final String FOREIGN_KEY_VIOLATION = "23503";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final List<GalleryMediaUpload> PHOTOS =
            List.of(new GalleryMediaUpload("photo.png", "image/png", new byte[] {1}));

    @Mock
    private CarDao carDao;

    @Mock
    private CarSearchDao carSearchDao;

    @Mock
    private UserService userService;

    @Mock
    private UserLocaleService userLocaleService;

    @Mock
    private CarAvailabilityService carAvailabilityService;

    @Mock
    private EmailService emailService;

    @Mock
    private StoredFileService storedFileService;

    @Mock
    private CarSearchService carSearchService;

    @Mock
    private AdminService adminService;

    @Mock
    private CarListingPolicyService carListingPolicyService;

    @Mock
    private CarMarketInsightService carMarketInsightService;

    @Mock
    private CarGalleryMediaService carGalleryMediaService;

    @Mock
    private CarExhaustionRowProcessor carExhaustionRowProcessor;

    @Mock
    private ReservationService reservationService;

    @Mock
    private CarModelService carModelService;

    @Mock
    private CarPictureService carPictureService;

    @InjectMocks
    private CarServiceImpl carService;

    @Test
    public void testCreateCar() {
        // 1.Arrange
        final long carId = 1L;
        final long ownerId = 2L;
        final long carModelId = 10L;
        final String plate = "testPlate";
        final Integer year = 2020;
        final Car.Powertrain powertrain = Car.Powertrain.GASOLINE;
        final Car.Transmission transmission = Car.Transmission.MANUAL;
        final Car car = Car.builder()
                .id(carId)
                .owner(User.identities(ownerId, "o@test.com", "O", "O"))
                .plate(plate)
                .year(year)
                .powertrain(powertrain)
                .transmission(transmission)
                .build();
        Mockito.when(carDao.createCar(ownerId, plate, carModelId, year, powertrain, transmission)).thenReturn(car);

        // 2.Act
        final Car result = carService.createCar(ownerId, plate, carModelId, year, powertrain, transmission);

        // 3.Assert
        Assertions.assertNotNull(result);
        Assertions.assertEquals(car, result);
        Assertions.assertEquals(carId, result.getId());
        Assertions.assertEquals(ownerId, result.getOwnerId());
        Assertions.assertEquals(plate, result.getPlate());
        Assertions.assertEquals(Optional.of(year), result.getYear());
        Assertions.assertEquals(powertrain, result.getPowertrain());
        Assertions.assertEquals(transmission, result.getTransmission());
    }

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
    @CsvSource({"ACTIVE, LACK_DOC", "UNAVAILABLE, LACK_DOC", "LACK_DOC, LACK_DOC", "PAUSED, PAUSED"})
    public void testReleaseAdminCarPauseOfACarThatLostItsModelMeanwhile(
            final Car.Status interrupted, final Car.Status expected) {
        // 1.Arrange: lenient, the owner's pause does not depend on the requirements
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(interrupted);
        car.pauseByAdmin();
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.lenient().when(carListingPolicyService.findMissingActivationRequirement(car, car.getOwner()))
                .thenReturn(Optional.of(CarActivationRequirement.MODEL));

        // 2.Act
        carService.releaseAdminCarPause(1L);

        // 3.Assert
        Assertions.assertEquals(expected, car.getStatus());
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

    @ParameterizedTest
    @EnumSource(value = Car.Status.class, names = {"ADMIN_PAUSED", "DEACTIVATED"})
    public void testPatchCarRejectsTheOwnersPauseOfACarTheyDoNotControl(final Car.Status current) {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(current);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(userService.findRolesForUser(2L)).thenReturn(List.of(UserRole.USER));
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
    public void testLockForStatusWriteLocksTheOwnerBeforeTheCar() {
        // 1.Arrange
        final AtomicBoolean ownerLocked = new AtomicBoolean();
        final AtomicBoolean carLockedAfterOwner = new AtomicBoolean();
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(activeCarOwnedBy(2L)));
        Mockito.when(userService.getUserByIdForUpdate(2L)).thenAnswer(invocation -> {
            ownerLocked.set(true);
            return Optional.of(User.identities(2L, "o@test.com", "O", "O"));
        });
        Mockito.doAnswer(invocation -> {
            carLockedAfterOwner.set(ownerLocked.get());
            return null;
        }).when(carDao).lockForReservationWrite(1L);

        // 2.Act
        carService.lockForStatusWrite(1L);

        // 3.Assert
        Assertions.assertTrue(carLockedAfterOwner.get());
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

    private static Car ownedCar(final long carId, final long ownerId) {
        return Car.builder()
                .id(carId)
                .owner(User.identities(ownerId, "owner@test.com", "Owner", "Test"))
                .plate("DEA001")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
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
    public void testLockForGalleryWriteLocksTheOwnerBeforeTheCar() {
        // 1.Arrange
        final AtomicBoolean ownerLocked = new AtomicBoolean();
        final AtomicBoolean carLockedAfterOwner = new AtomicBoolean();
        Mockito.when(userService.getUserByIdForUpdate(2L)).thenAnswer(invocation -> {
            ownerLocked.set(true);
            return Optional.of(User.identities(2L, "o@test.com", "O", "O"));
        });
        Mockito.when(carDao.getCarByIdForUpdate(1L)).thenAnswer(invocation -> {
            carLockedAfterOwner.set(ownerLocked.get());
            return Optional.of(activeCarOwnedBy(2L));
        });

        // 2.Act
        carService.lockForGalleryWrite(2L, 1L);

        // 3.Assert
        Assertions.assertTrue(carLockedAfterOwner.get());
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
    public void testPatchCarRejectsDeactivationByStatus() {
        // 1.Arrange
        final Car car = activeCarOwnedBy(2L);
        Mockito.when(carDao.getCarById(1L)).thenReturn(Optional.of(car));
        Mockito.when(userService.findRolesForUser(2L)).thenReturn(List.of(UserRole.USER));
        final CarPatchCommand patch = CarPatchCommand.builder().status(Car.Status.DEACTIVATED).build();

        // 2.Act and 3.Assert
        Assertions.assertThrows(CarStatusTransitionConflictException.class, () -> carService.patchCar(1L, patch, 2L));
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
    public void testRefreshExhaustedCarsReachesTheNextCarWhenOneFails() {
        // 1.Arrange
        final Instant now = Instant.parse("2026-05-01T12:00:00Z");
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.ACTIVE, null, 200)).thenReturn(List.of(1L, 2L));
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.UNAVAILABLE, null, 200)).thenReturn(List.of());
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(1L, 2L), now))
                .thenReturn(Map.of(1L, false, 2L, false));
        Mockito.when(carExhaustionRowProcessor.markUnavailableIfExhausted(1L, now))
                .thenThrow(new IllegalStateException("lock timeout"));
        Mockito.when(carExhaustionRowProcessor.markUnavailableIfExhausted(2L, now)).thenReturn(true);

        // 2.Act
        final int changed = carService.refreshExhaustedCars(now);

        // 3.Assert
        Assertions.assertEquals(1, changed);
    }

    @Test
    public void testRefreshExhaustedCarsReachesTheNextBatchAndTheUnavailableCarsWhenABatchCannotBeRead() {
        // 1.Arrange
        final Instant now = Instant.parse("2026-05-01T12:00:00Z");
        final List<Long> unreadable = LongStream.rangeClosed(1, 200).boxed().toList();
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.ACTIVE, null, 200)).thenReturn(unreadable);
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.ACTIVE, 200L, 200)).thenReturn(List.of(201L));
        Mockito.when(carDao.findCarIdsByStatusAfter(Car.Status.UNAVAILABLE, null, 200)).thenReturn(List.of(300L));
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(unreadable, now))
                .thenThrow(new IllegalStateException("query timeout"));
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(201L), now))
                .thenReturn(Map.of(201L, false));
        Mockito.when(carAvailabilityService.hasRiderBookableSegmentsByCarIds(List.of(300L), now))
                .thenReturn(Map.of(300L, true));
        Mockito.when(carExhaustionRowProcessor.markUnavailableIfExhausted(201L, now)).thenReturn(true);
        Mockito.when(carExhaustionRowProcessor.republishIfBookable(300L, now)).thenReturn(true);

        // 2.Act
        final int changed = carService.refreshExhaustedCars(now);

        // 3.Assert
        Assertions.assertEquals(2, changed);
    }

    private static Car carWithInsurance(final long storedFileId, final Car.Status status) {
        final Car car = activeCarOwnedBy(2L);
        car.setStatus(status);
        car.setInsuranceFile(storedFile(storedFileId));
        return car;
    }

    private static StoredFile storedFile(final long id) {
        return StoredFile.identified(
                id, User.identities(2L, "o@test.com", "O", "O"), "policy.pdf", "application/pdf", PDF, null);
    }

    private static Car carLastChangedIn2020(final long ownerId) {
        return Car.builder()
                .id(1L)
                .owner(User.identities(ownerId, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .description("Original")
                .updatedAt(OffsetDateTime.parse("2020-01-01T10:00:00Z"))
                .build();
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
    public void testClearCarModelsLocksTheCarsInIdOrderAndNoOwner() {
        // 1.Arrange
        final Car last = carOfModel(5L, 7L, Car.Status.ACTIVE);
        final Car first = carOfModel(3L, 7L, Car.Status.ACTIVE);
        final List<String> locks = new ArrayList<>();
        Mockito.when(carDao.findCarsByModelIds(List.of(7L))).thenReturn(List.of(last, first));
        Mockito.when(carDao.getCarByIdForUpdate(Mockito.anyLong())).thenAnswer(invocation -> {
            final long carId = invocation.getArgument(0);
            locks.add("car " + carId);
            return Optional.of(carId == 3L ? first : last);
        });
        Mockito.lenient().when(userService.getUserByIdForUpdate(Mockito.anyLong())).thenAnswer(invocation -> {
            locks.add("owner " + invocation.getArgument(0));
            return Optional.empty();
        });

        // 2.Act
        carService.clearCarModels(List.of(7L));

        // 3.Assert
        Assertions.assertEquals(List.of("car 3", "car 5"), locks);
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
        Mockito.when(carExhaustionRowProcessor.republishInNewTransaction(Mockito.eq(1L), Mockito.any(Instant.class)))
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

    private static Car activeCarOwnedBy(final long ownerId) {
        return Car.builder()
                .id(1L)
                .owner(User.identities(ownerId, "o@test.com", "O", "O"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .description("Original")
                .build();
    }

    // ---- Public browse: which query answers it is the service's decision ----

    private static final LocalDate BROWSE_DATE = LocalDate.of(2030, 1, 1);
    private static final CarCard CARD =
            CarCard.builder().carId(42L).status(Car.Status.ACTIVE).dayPrice(new BigDecimal("50")).build();

    @Test
    public void testAnUnfilteredBrowseByLowestPriceUsesTheCheapestQuery() {
        // 1. Arrange
        final Page<CarCard> cheapest = new Page<>(List.of(CARD), 0, 12, 0);
        Mockito.when(carSearchService.publicBrowseMinBookableWallDate()).thenReturn(BROWSE_DATE);
        Mockito.when(carSearchDao.getCheapestCarCards(0, 12, BROWSE_DATE, null)).thenReturn(cheapest);

        // 2. Act
        final Page<CarCardWithMarket> result = carService.browseCarCards(
                CarSearchRequest.builder().sort("price,asc").page(0).uiPageSize(12).build());

        // 3. Assert
        Assertions.assertEquals(List.of(new CarCardWithMarket(CARD, null)), result.getContent());
    }

    @Test
    public void testFindSimilarCarCardsLooksFromTheFirstBookableDay() {
        // 1. Arrange
        final Page<CarCard> similar = new Page<>(List.of(CARD), 1, 4, 5);
        Mockito.when(carSearchService.publicBrowseMinBookableWallDate()).thenReturn(BROWSE_DATE);
        Mockito.when(carSearchDao.findSimilarCarCards(7L, 1, 4, BROWSE_DATE)).thenReturn(similar);

        // 2. Act
        final Page<CarCardWithMarket> result = carService.findSimilarCarCards(7L, 1, 4);

        // 3. Assert
        Assertions.assertEquals(List.of(new CarCardWithMarket(CARD, null)), result.getContent());
    }

    @Test
    public void testAFilteredBrowseUsesTheFullSearch() {
        // 1. Arrange — choosing two of the three market bands is a filter
        final CarSearchRequest request = CarSearchRequest.builder()
                .sort("price,asc").page(0).uiPageSize(12)
                .priceMarketPositions(List.of(PriceMarketPosition.BELOW_MARKET, PriceMarketPosition.AT_MARKET))
                .build();
        final CarSearchCriteria criteria = CarSearchCriteria.builder().build();
        final Page<CarCard> searched = new Page<>(List.of(CARD), 0, 12, 0);
        Mockito.when(carSearchService.buildSearchCriteria(request)).thenReturn(criteria);
        Mockito.when(carSearchDao.searchCarCards(criteria)).thenReturn(searched);

        // 2. Act
        final Page<CarCardWithMarket> result = carService.browseCarCards(request);

        // 3. Assert
        Assertions.assertEquals(List.of(new CarCardWithMarket(CARD, null)), result.getContent());
    }

    @Test
    public void testEveryMarketBandIsNoFilterSoTheShortcutStillApplies() {
        // 1. Arrange
        final Page<CarCard> recent = new Page<>(List.of(CARD), 0, 12, 0);
        Mockito.when(carSearchService.publicBrowseMinBookableWallDate()).thenReturn(BROWSE_DATE);
        Mockito.when(carSearchDao.getMostRecentCarCards(0, 12, BROWSE_DATE, null)).thenReturn(recent);

        // 2. Act
        final Page<CarCardWithMarket> result = carService.browseCarCards(CarSearchRequest.builder()
                .sort("date,desc").page(0).uiPageSize(12)
                .priceMarketPositions(List.of(PriceMarketPosition.values()))
                .build());

        // 3. Assert
        Assertions.assertEquals(List.of(new CarCardWithMarket(CARD, null)), result.getContent());
    }

    private static ConsumerCarCardMarketContext marketContextOf(final CarCard card) {
        return ConsumerCarCardMarketContext.fromInsight(
                new CarPriceMarketInsight(BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, 3), card.getDayPrice()).orElseThrow();
    }

    @Test
    public void testTheCardsOfAnOwnerComeWithTheirMarketContextInTheSamePage() {
        // 1. Arrange
        final ConsumerCarCardMarketContext context = marketContextOf(CARD);
        final OwnerCarSearchCriteria criteria = OwnerCarSearchCriteria.builderFor(2L).build();
        Mockito.when(carDao.getOwnerCarCards(criteria)).thenReturn(new Page<>(List.of(CARD), 1, 12, 13));
        Mockito.when(carMarketInsightService.resolveConsumerPriceMarketContexts(List.of(CARD)))
                .thenReturn(Map.of(42L, context));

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
        Mockito.when(carDao.findAllCarsPaginated(List.of(), 1, 2))
                .thenReturn(new Page<>(List.of(ownedCar(42L, 1L)), 1, 2, 3));
        Mockito.when(carDao.findCarCards(List.of(42L))).thenReturn(List.of(CARD));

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
