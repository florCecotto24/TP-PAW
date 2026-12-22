package ar.edu.itba.paw.services.user;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.admin.AdminCannotBlockGrantorException;
import ar.edu.itba.paw.exception.admin.AdminCannotUnblockRefundDebtorException;
import ar.edu.itba.paw.exception.admin.AdminCannotBlockSelfException;
import ar.edu.itba.paw.exception.admin.AdminCannotPauseAdminCarException;
import ar.edu.itba.paw.exception.admin.AdminCannotResumeOwnCarException;
import ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException;
import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CatalogEntryValidatedException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.user.UserDeletedException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarBrand;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.email.listing.CarRejectedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.security.UserRole;

import ar.edu.itba.paw.services.car.CarBrandService;
import ar.edu.itba.paw.services.car.CarModelService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.reservation.ReservationMessageService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.reservation.ReservationWorkflowService;
import ar.edu.itba.paw.services.support.RecordingEmailService;
@ExtendWith(MockitoExtension.class)
public class AdminServiceImplTest {

    @Mock
    private UserService userService;

    @Mock
    private CarService carService;

    @Mock
    private UserLocaleService userLocaleService;

    @Mock
    private CarBrandService carBrandService;

    @Mock
    private CarModelService carModelService;

    @Mock
    private ReservationService reservationService;

    @Mock
    private ReservationWorkflowService reservationWorkflowService;

    @Mock
    private ReservationMessageService reservationMessageService;

    private final RecordingEmailService emailService = RecordingEmailService.create();

    private final PasswordEncoder passwordEncoder = new PasswordEncoder() {
        @Override
        public String encode(final CharSequence rawPassword) {
            return "HASH";
        }

        @Override
        public boolean matches(final CharSequence rawPassword, final String encodedPassword) {
            return false;
        }
    };

    @Mock
    private PasswordResetService passwordResetService;

    @Mock
    private UserAccountDeletionService userAccountDeletionService;

    private AdminServiceImpl adminService;

    @BeforeEach
    public void setUp() {
        adminService = new AdminServiceImpl(
                userService,
                userLocaleService,
                carService,
                carBrandService,
                carModelService,
                reservationService,
                reservationWorkflowService,
                reservationMessageService,
                emailService,
                passwordEncoder,
                passwordResetService,
                userAccountDeletionService);
    }

    @Test
    public void testCreateAdminUserReturnsCreatedAdminUser() {
        // 1. Arrange
        final User created = User.builder()
                .id(99L)
                .email("newadmin@test.com")
                .forename("New")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .roleAssignedBy(10L)
                .emailValidated(true)
                .build();
        Mockito.when(userService.findRolesForUser(10L)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(userService.createAdminUserWithEncodedPassword(
                        Mockito.eq("newadmin@test.com"),
                        Mockito.eq("New"),
                        Mockito.eq("Admin"),
                        Mockito.eq("HASH"),
                        Mockito.eq(10L)))
                .thenReturn(created);

        // 2. Act
        final User result = adminService.createAdminUser(
                "newadmin@test.com", "New", "Admin", 10L, Locale.ENGLISH);

        // 3. Assert: returns the user produced by the service and does not throw
        Assertions.assertNotNull(result);
        Assertions.assertEquals(99L, result.getId());
        Assertions.assertEquals(UserRole.ADMIN, result.getUserRole());
    }

    @Test
    public void testCreateAdminUserPropagatesValidationException() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(10L)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(userService.createAdminUserWithEncodedPassword(
                        Mockito.eq("x@test.com"),
                        Mockito.eq("X"),
                        Mockito.eq("Y"),
                        Mockito.eq("HASH"),
                        Mockito.eq(10L)))
                .thenThrow(new AdminPromoterNotAdminException());

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.createAdminUser(
                        "x@test.com", "X", "Y", 10L, Locale.ENGLISH));
    }

    @Test
    public void testCreateAdminUserRejectsNonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.createAdminUser(
                        "x@test.com", "X", "Y", 99L, Locale.ENGLISH));
    }

    @Test
    public void testBlockUserRejectsNonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.blockUser(50L, 99L));
    }

    private static final long GRANTOR_ID = 10L;
    private static final long ACTING_ADMIN_ID = 20L;
    private static final User CAR_OWNER = User.identities(50L, "owner@test.com", "Car", "Owner");
    private static final long PROMOTED_ADMIN_ID = 30L;
    private static final long DELETED_USER_ID = 40L;

    private static User admin(final long id, final Long grantorId) {
        return User.builder()
                .id(id)
                .email("admin" + id + "@test.com")
                .forename("Admin")
                .surname(String.valueOf(id))
                .userRole(UserRole.ADMIN)
                .roleAssignedBy(grantorId)
                .emailValidated(true)
                .build();
    }

    /** Hierarchy GRANTOR → ACTING_ADMIN → PROMOTED_ADMIN, with ACTING_ADMIN as the caller. */
    private void givenAdminHierarchy() {
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.lenient().when(userService.getUserById(GRANTOR_ID)).thenReturn(Optional.of(admin(GRANTOR_ID, null)));
        Mockito.lenient().when(userService.getUserById(ACTING_ADMIN_ID))
                .thenReturn(Optional.of(admin(ACTING_ADMIN_ID, GRANTOR_ID)));
        Mockito.lenient().when(userService.getUserById(PROMOTED_ADMIN_ID))
                .thenReturn(Optional.of(admin(PROMOTED_ADMIN_ID, ACTING_ADMIN_ID)));
    }

    @Test
    public void testBlockUserRejectsBlockingOwnGrantor() {
        // 1. Arrange
        givenAdminHierarchy();

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotBlockGrantorException.class,
                () -> adminService.blockUser(GRANTOR_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testBlockUserAllowsBlockingAnAdminTheCallerPromoted() {
        // 1. Arrange
        givenAdminHierarchy();

        // 2. Act and 3. Assert
        Assertions.assertDoesNotThrow(() -> adminService.blockUser(PROMOTED_ADMIN_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testDeleteUserRejectsDeletingOwnGrantor() {
        // 1. Arrange
        givenAdminHierarchy();

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotBlockGrantorException.class,
                () -> adminService.deleteUser(GRANTOR_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testDeleteUserAllowsDeletingAnAdminTheCallerPromoted() {
        // 1. Arrange
        givenAdminHierarchy();

        // 2. Act and 3. Assert
        Assertions.assertDoesNotThrow(() -> adminService.deleteUser(PROMOTED_ADMIN_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testBlockUserRejectsDeletedAccount() {
        // 1. Arrange
        givenAdminHierarchy();
        Mockito.when(userService.getUserById(DELETED_USER_ID)).thenReturn(Optional.of(deletedUser(DELETED_USER_ID)));

        // 2. Act and 3. Assert
        Assertions.assertThrows(UserDeletedException.class,
                () -> adminService.blockUser(DELETED_USER_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testUnblockUserRejectsDeletedAccount() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(userService.getUserById(DELETED_USER_ID)).thenReturn(Optional.of(deletedUser(DELETED_USER_ID)));

        // 2. Act and 3. Assert
        Assertions.assertThrows(UserDeletedException.class,
                () -> adminService.unblockUser(DELETED_USER_ID, ACTING_ADMIN_ID));
    }

    private static User deletedUser(final long id) {
        final User user = User.builder().id(id).email("gone@test.com").forename("Gone").surname("User").build();
        user.anonymize(OffsetDateTime.now(), "unusable-hash");
        return user;
    }

    @Test
    public void testUnblockUserRejectsUnblockingYourself() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotBlockSelfException.class,
                () -> adminService.unblockUser(ACTING_ADMIN_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testUnblockUserRejectsUnblockingOwnGrantor() {
        // 1. Arrange
        givenAdminHierarchy();

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotBlockGrantorException.class,
                () -> adminService.unblockUser(GRANTOR_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testUnblockUserAllowsUnblockingAnAdminTheCallerPromoted() {
        // 1. Arrange
        givenAdminHierarchy();

        // 2. Act and 3. Assert
        Assertions.assertDoesNotThrow(() -> adminService.unblockUser(PROMOTED_ADMIN_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testUnblockUserRejectsAnOwnerWhoStillOwesARefundReceipt() {
        // 1. Arrange
        givenAdminHierarchy();
        Mockito.when(reservationService.findOverdueRefundProofReservationIdsForOwner(PROMOTED_ADMIN_ID))
                .thenReturn(List.of(7L));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotUnblockRefundDebtorException.class,
                () -> adminService.unblockUser(PROMOTED_ADMIN_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testUnblockUserRejectsNonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.unblockUser(50L, 99L));
    }

    @Test
    public void testValidateCatalogEntryAlsoValidatesPendingBrand() {
        // 1. Arrange — pending brand + pending model; approving the model must validate both.
        // The stubs only load the entities: the validated flags are flipped by the SUT itself.
        final long brandId = 3L;
        final long modelId = 8L;
        final CarBrand brand = CarBrand.builder().id(brandId).name("Pirulete").validated(false).build();
        final CarModel model = CarModel.builder()
                .id(modelId)
                .name("Piruloto")
                .brand(brand)
                .validated(false)
                .type(Car.Type.CONVERTIBLE)
                .build();
        givenModel(model);
        Mockito.when(carService.markModelValidated(modelId)).thenReturn(List.of());
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));

        // 2. Act
        adminService.validateCatalogEntry(modelId, ACTING_ADMIN_ID);

        // 3. Assert — state mutated by the SUT on the loaded entities.
        Assertions.assertTrue(brand.isValidated());
        Assertions.assertTrue(model.isValidated());
    }

    @Test
    public void testValidateCatalogEntrySkipsAlreadyValidatedBrand() {
        // 1. Arrange — brand already validated; only the model is pending.
        final long brandId = 3L;
        final long modelId = 8L;
        final CarBrand brand = CarBrand.builder().id(brandId).name("Toyota").validated(true).build();
        final CarModel model = CarModel.builder()
                .id(modelId)
                .name("Corolla")
                .brand(brand)
                .validated(false)
                .type(Car.Type.SEDAN)
                .build();
        givenModel(model);
        Mockito.when(carService.markModelValidated(modelId)).thenReturn(List.of());
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));

        // 2. Act
        final CarModel approved = adminService.validateCatalogEntry(modelId, ACTING_ADMIN_ID);

        // 3. Assert — brand stays validated; model validated by the SUT.
        Assertions.assertTrue(brand.isValidated());
        Assertions.assertSame(model, approved);
        Assertions.assertTrue(approved.isValidated());
    }

    @Test
    public void testValidateCatalogEntryMailsTheOwnerOfACarOfThePendingModel() {
        // 1. Arrange
        givenModel(pendingModel(8L, "Piruloto"));
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carService.markModelValidated(8L)).thenReturn(List.of(carWithoutModel(5L, Car.Status.ACTIVE)));
        Mockito.when(userLocaleService.resolveMailLocaleFor(CAR_OWNER)).thenReturn(Locale.ENGLISH);

        // 2. Act
        adminService.validateCatalogEntry(8L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertEquals(1, emailService.mailedCarApprovals().size());
        Assertions.assertEquals("Pirulete Piruloto", emailService.mailedCarApprovals().get(0).getVehicleLabel());
        Assertions.assertTrue(emailService.mailedCarApprovals().get(0).isBrandValidated());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void testValidateCatalogEntryOfAnApprovedModelMailsNobody(final boolean brandValidated) {
        // 1. Arrange
        final CarModel model = pendingModel(8L, "Piruloto");
        model.setValidated(true);
        model.getBrand().setValidated(brandValidated);
        givenModel(model);
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.lenient().when(carService.markModelValidated(8L))
                .thenReturn(List.of(carWithoutModel(5L, Car.Status.ACTIVE)));
        Mockito.lenient().when(userLocaleService.resolveMailLocaleFor(CAR_OWNER)).thenReturn(Locale.ENGLISH);

        // 2. Act
        final CarModel approved = adminService.validateCatalogEntry(8L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertSame(model, approved);
        Assertions.assertTrue(approved.getBrand().isValidated());
        Assertions.assertTrue(emailService.mailedCarApprovals().isEmpty());
    }

    @Test
    public void testPromoteUserToAdminRejectsNonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.promoteUserToAdmin(50L, 99L));
    }

    @Test
    public void testDemoteUserFromAdminRejectsNonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.demoteUserFromAdmin(50L, 99L));
    }

    @Test
    public void testBlockUserRejectsBlockingYourself() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotBlockSelfException.class,
                () -> adminService.blockUser(ACTING_ADMIN_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testDeleteUserRejectsDeletingYourself() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotBlockSelfException.class,
                () -> adminService.deleteUser(ACTING_ADMIN_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testDeleteUserRejectsNonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.deleteUser(50L, 99L));
    }

    @Test
    public void testDeleteUserRejectsAnUnknownTarget() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(userService.getUserById(DELETED_USER_ID)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> adminService.deleteUser(DELETED_USER_ID, ACTING_ADMIN_ID));
    }

    @Test
    public void testAdminPauseCarRejectsNonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.adminPauseCar(5L, 99L));
    }

    @Test
    public void testAdminPauseCarRejectsAnUnknownCar() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carService.getCarById(5L)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> adminService.adminPauseCar(5L, ACTING_ADMIN_ID));
    }

    @Test
    public void testAdminPauseCarRejectsACarOfAnAdmin() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        final Car car = Car.builder()
                .id(5L)
                .owner(admin(GRANTOR_ID, null))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        Mockito.when(carService.getCarById(5L)).thenReturn(Optional.of(car));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotPauseAdminCarException.class,
                () -> adminService.adminPauseCar(5L, ACTING_ADMIN_ID));
    }

    private static Car carOfAUser() {
        return Car.builder()
                .id(5L)
                .owner(User.identities(50L, "owner@test.com", "Owner", "Test"))
                .plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
    }

    @Test
    public void testAdminPauseCarMailsTheOwnerOfACarWithoutModel() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        final Car car = carOfAUser();
        Mockito.when(carService.getCarById(5L)).thenReturn(Optional.of(car));
        Mockito.when(carService.markCarAsAdminPaused(5L)).thenReturn(true);
        Mockito.when(userLocaleService.resolveMailLocaleFor(car.getOwner())).thenReturn(Locale.ENGLISH);

        // 2. Act
        adminService.adminPauseCar(5L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertEquals(1, emailService.mailedCarPauses().size());
        Assertions.assertEquals("owner@test.com", emailService.mailedCarPauses().get(0).getOwnerEmail());
    }

    @Test
    public void testAdminPauseCarDoesNotMailTheOwnerOfACarAlreadyPausedByAnAdmin() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carService.getCarById(5L)).thenReturn(Optional.of(carOfAUser()));
        Mockito.when(carService.markCarAsAdminPaused(5L)).thenReturn(false);

        // 2. Act
        adminService.adminPauseCar(5L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertTrue(emailService.mailedCarPauses().isEmpty());
    }

    @Test
    public void testAdminResumeCarRejectsAnAdminThatOwnsTheCar() {
        // 1. Arrange - the owner was promoted after another admin paused the car
        final Car car = carOfAUser();
        Mockito.when(userService.findRolesForUser(50L)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carService.getCarById(5L)).thenReturn(Optional.of(car));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminCannotResumeOwnCarException.class,
                () -> adminService.adminResumeCar(5L, 50L));
    }

    @Test
    public void testAdminResumeCarRejectsNonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> adminService.adminResumeCar(5L, 99L));
    }

    @Test
    public void testCatalogModerationRejectsANonAdminCaller() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(99L)).thenReturn(List.of(UserRole.USER));

        // 2. Act and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class, () -> adminService.rejectCatalogEntry(8L, 99L));
    }

    @Test
    public void testValidateCarBrandReturnsTheApprovedBrand() {
        // 1. Arrange
        final CarBrand approved = CarBrand.builder().id(3L).name("Fiat").validated(true).build();
        Mockito.when(carBrandService.findByIdForUpdate(3L)).thenReturn(
                Optional.of(CarBrand.builder().id(3L).name("Fiat").validated(false).build()));
        Mockito.when(carBrandService.markAsValidated(3L)).thenReturn(approved);
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));

        // 2. Act
        final CarBrand result = adminService.validateCarBrand(3L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertSame(approved, result);
    }

    @Test
    public void testValidateCarBrandRejectsAnUnknownBrand() {
        // 1. Arrange
        Mockito.when(carBrandService.findByIdForUpdate(3L)).thenReturn(Optional.empty());
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));

        // 2. Act and 3. Assert
        Assertions.assertThrows(CarBrandNotFoundException.class, () -> adminService.validateCarBrand(3L, ACTING_ADMIN_ID));
    }

    @Test
    public void testValidateCatalogEntryRejectsAnUnknownModel() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carModelService.findById(8L)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        Assertions.assertThrows(CarModelNotFoundException.class, () -> adminService.validateCatalogEntry(8L, ACTING_ADMIN_ID));
    }

    @Test
    public void testRejectCatalogEntryRejectsAnUnknownModel() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carModelService.findById(8L)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        Assertions.assertThrows(CarModelNotFoundException.class, () -> adminService.rejectCatalogEntry(8L, ACTING_ADMIN_ID));
    }

    @Test
    public void testRejectCatalogEntryRejectsAValidatedModel() {
        // 1. Arrange
        final CarModel model = CarModel.builder().id(8L).name("Cronos").validated(true).type(Car.Type.SEDAN)
                .brand(CarBrand.builder().id(3L).name("Fiat").validated(true).build()).build();
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        givenModel(model);

        // 2. Act
        final CatalogEntryValidatedException thrown = Assertions.assertThrows(
                CatalogEntryValidatedException.class, () -> adminService.rejectCatalogEntry(8L, ACTING_ADMIN_ID));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CATALOG_MODEL_VALIDATED, thrown.getMessageCode());
    }

    @Test
    public void testRejectCarBrandRejectsAValidatedBrand() {
        // 1. Arrange
        final CarBrand brand = CarBrand.builder().id(3L).name("Fiat").validated(true).build();
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carBrandService.findByIdForUpdate(3L)).thenReturn(Optional.of(brand));

        // 2. Act
        final CatalogEntryValidatedException thrown = Assertions.assertThrows(
                CatalogEntryValidatedException.class, () -> adminService.rejectCarBrand(3L, ACTING_ADMIN_ID));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CATALOG_BRAND_VALIDATED, thrown.getMessageCode());
    }

    @Test
    public void testRejectCarBrandRejectsAnUnknownBrand() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carBrandService.findByIdForUpdate(3L)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        Assertions.assertThrows(CarBrandNotFoundException.class, () -> adminService.rejectCarBrand(3L, ACTING_ADMIN_ID));
    }

    @ParameterizedTest
    @CsvSource({"1, true", "2, false"})
    public void testRejectCatalogEntryMailsTheOwnerWhatWasRejected(final int modelsOfBrand, final boolean brandRejected) {
        // 1. Arrange: a pending brand goes with its only model
        final CarModel model = pendingModel(8L, "Piruloto");
        givenRejectedCars(List.of(8L), Map.of(8L, List.of(carWithoutModel(5L, Car.Status.LACK_DOC))));
        givenModel(model);
        Mockito.when(carModelService.countByBrandId(3L)).thenReturn(modelsOfBrand);

        // 2. Act
        adminService.rejectCatalogEntry(8L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertEquals(1, emailService.mailedCarRejections().size());
        final CarRejectedByAdminOwnerEmailPayload mail = emailService.mailedCarRejections().get(0);
        Assertions.assertEquals("owner@test.com", mail.getOwnerEmail());
        Assertions.assertEquals("Pirulete Piruloto", mail.getVehicleLabel());
        Assertions.assertEquals(brandRejected, mail.isBrandRejected());
        Assertions.assertTrue(mail.isModelRejected());
    }

    @Test
    public void testRejectCarBrandMailsOncePerCarOfItsModels() {
        // 1. Arrange
        final CarModel first = pendingModel(8L, "Piruloto");
        final CarModel second = pendingModel(9L, "Pirulin");
        givenRejectedCars(List.of(8L, 9L), Map.of(
                8L, List.of(carWithoutModel(5L, Car.Status.LACK_DOC), carWithoutModel(6L, Car.Status.LACK_DOC)),
                9L, List.of(carWithoutModel(7L, Car.Status.LACK_DOC))));
        Mockito.when(carBrandService.findByIdForUpdate(3L)).thenReturn(Optional.of(first.getBrand()));
        Mockito.when(carModelService.findByBrandIdOrdered(3L)).thenReturn(List.of(second, first));
        Mockito.when(carModelService.findByIdForUpdate(8L)).thenReturn(Optional.of(first));
        Mockito.when(carModelService.findByIdForUpdate(9L)).thenReturn(Optional.of(second));

        // 2. Act
        adminService.rejectCarBrand(3L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertEquals(
                List.of("5 Pirulete Piruloto", "6 Pirulete Piruloto", "7 Pirulete Pirulin"),
                emailService.mailedCarRejections().stream()
                        .map(mail -> mail.getCarId() + " " + mail.getVehicleLabel())
                        .collect(Collectors.toList()));
        Assertions.assertTrue(emailService.mailedCarRejections().stream()
                .allMatch(CarRejectedByAdminOwnerEmailPayload::isBrandRejected));
    }

    @ParameterizedTest
    @CsvSource({"LACK_DOC, false", "PAUSED, true", "ADMIN_PAUSED, true"})
    public void testTheRejectionMailSaysWhetherTheCarIsStillPaused(final Car.Status status, final boolean paused) {
        // 1. Arrange
        givenRejectedCars(List.of(8L), Map.of(8L, List.of(carWithoutModel(5L, status))));
        givenModel(pendingModel(8L, "Piruloto"));

        // 2. Act
        adminService.rejectCatalogEntry(8L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertEquals(paused, emailService.mailedCarRejections().get(0).isCarPaused());
    }

    @Test
    public void testRejectCatalogEntryDoesNotMailTheOwnerOfADeactivatedCar() {
        // 1. Arrange
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        givenModel(pendingModel(8L, "Piruloto"));
        Mockito.when(carService.clearCarModels(List.of(8L)))
                .thenReturn(Map.of(8L, List.of(carWithoutModel(5L, Car.Status.DEACTIVATED))));

        // 2. Act
        adminService.rejectCatalogEntry(8L, ACTING_ADMIN_ID);

        // 3. Assert
        Assertions.assertTrue(emailService.mailedCarRejections().isEmpty());
    }

    @Test
    public void testRejectCatalogEntryDecidesWithTheModelReadUnderTheLock() {
        // 1. Arrange - another admin approved the model after this request read it
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carModelService.findById(8L)).thenReturn(Optional.of(pendingModel(8L, "Piruloto")));
        final CarModel approved = pendingModel(8L, "Piruloto");
        approved.setValidated(true);
        Mockito.when(carModelService.findByIdForUpdate(8L)).thenReturn(Optional.of(approved));

        // 2. Act
        final CatalogEntryValidatedException thrown = Assertions.assertThrows(
                CatalogEntryValidatedException.class, () -> adminService.rejectCatalogEntry(8L, ACTING_ADMIN_ID));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.CATALOG_MODEL_VALIDATED, thrown.getMessageCode());
    }

    @Test
    public void testValidateCatalogEntryOfAModelRejectedMeanwhileIsNotFound() {
        // 1. Arrange - another admin rejected the model after this request read it
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carModelService.findById(8L)).thenReturn(Optional.of(pendingModel(8L, "Piruloto")));
        Mockito.when(carModelService.findByIdForUpdate(8L)).thenReturn(Optional.empty());

        // 2. Act and 3. Assert
        Assertions.assertThrows(CarModelNotFoundException.class, () -> adminService.validateCatalogEntry(8L, ACTING_ADMIN_ID));
    }

    private void givenModel(final CarModel model) {
        Mockito.when(carModelService.findById(model.getId())).thenReturn(Optional.of(model));
        Mockito.when(carModelService.findByIdForUpdate(model.getId())).thenReturn(Optional.of(model));
    }

    private void givenRejectedCars(final List<Long> modelIds, final Map<Long, List<Car>> carsByModel) {
        Mockito.when(userService.findRolesForUser(ACTING_ADMIN_ID)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(carService.clearCarModels(modelIds)).thenReturn(carsByModel);
        Mockito.when(userLocaleService.resolveMailLocaleFor(CAR_OWNER)).thenReturn(Locale.ENGLISH);
    }

    private static CarModel pendingModel(final long id, final String name) {
        return CarModel.builder().id(id).name(name).validated(false).type(Car.Type.CONVERTIBLE)
                .brand(CarBrand.builder().id(3L).name("Pirulete").validated(false).build()).build();
    }

    private static Car carWithoutModel(final long id, final Car.Status status) {
        return Car.builder()
                .id(id)
                .owner(CAR_OWNER)
                .plate("ABC" + id)
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(status)
                .build();
    }

    @Test
    public void testListUsersFiltersByTheAdminRoleWhateverItsCase() {
        // 1. Arrange
        final Page<User> admins = new Page<>(List.of(admin(GRANTOR_ID, null)), 0, 10, 1);
        Mockito.when(userService.findUsersPaginated(0, 10, null, UserRole.ADMIN, "ann")).thenReturn(admins);

        // 2. Act
        final Page<User> result = adminService.listUsers(0, 10, null, " ADMIN ", "ann");

        // 3. Assert
        Assertions.assertSame(admins, result);
    }

    @Test
    public void testListUsersFiltersByTheUserRole() {
        // 1. Arrange
        final Page<User> users = new Page<>(List.of(), 0, 10, 0);
        Mockito.when(userService.findUsersPaginated(0, 10, true, UserRole.USER, null)).thenReturn(users);

        // 2. Act
        final Page<User> result = adminService.listUsers(0, 10, true, "user", null);

        // 3. Assert
        Assertions.assertSame(users, result);
    }

    @Test
    public void testListUsersWithABlankRoleAsksForEveryRole() {
        // 1. Arrange
        final Page<User> everyone = new Page<>(List.of(), 0, 10, 0);
        Mockito.when(userService.findUsersPaginated(0, 10, null, null, null)).thenReturn(everyone);

        // 2. Act
        final Page<User> result = adminService.listUsers(0, 10, null, "  ", null);

        // 3. Assert
        Assertions.assertSame(everyone, result);
    }

    @Test
    public void testListUsersRejectsAnUnknownRole() {
        // 1. Arrange — no stub: the role is refused before the lookup

        // 2. Act and 3. Assert
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> adminService.listUsers(0, 10, null, "superuser", null));
    }
}
