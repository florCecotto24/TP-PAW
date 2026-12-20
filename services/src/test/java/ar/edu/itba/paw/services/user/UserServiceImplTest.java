package ar.edu.itba.paw.services.user;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.admin.AdminCannotDemoteGrantorException;
import ar.edu.itba.paw.exception.admin.AdminCannotDemoteSelfException;
import ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException;
import ar.edu.itba.paw.exception.admin.UserAlreadyAdminException;
import ar.edu.itba.paw.exception.user.EmailAlreadyExistsException;
import ar.edu.itba.paw.exception.user.IncorrectCurrentPasswordException;
import ar.edu.itba.paw.exception.user.InvalidProfileBirthDateException;
import ar.edu.itba.paw.exception.user.InvalidProfilePhoneException;
import ar.edu.itba.paw.exception.user.InvalidUserFieldLengthException;
import ar.edu.itba.paw.exception.user.RegistrationPasswordException;
import ar.edu.itba.paw.exception.user.SessionRevokedException;
import ar.edu.itba.paw.exception.user.UserDeletedException;
import ar.edu.itba.paw.exception.user.UserForbiddenException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.profile.UserPatchCommand;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.models.util.security.OtpCodeDigest;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.persistence.user.UserDao;
import ar.edu.itba.paw.policy.UserValidationPolicy;
import ar.edu.itba.paw.policy.VerificationCodePolicy;

import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.email.EmailService;
import ar.edu.itba.paw.services.support.InMemoryPasswordResetCodeDao;
import ar.edu.itba.paw.services.user.AdminService;
/**
 * Not tested here: {@code markDeleted}. It only hashes a fresh random secret and hands it to
 * {@code UserDao.markDeleted}, whose effect on the row is tested in {@code UserJpaDaoTest}; checking the
 * arguments from here would need an argument captor (banned by {@code testing.md}).
 */
@ExtendWith(MockitoExtension.class)
public class UserServiceImplTest {

    @Mock
    private UserDao userDao;

    @Mock
    private EmailService emailService;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private EmailVerificationService emailVerificationService;

    @Mock
    private CarService carService;

    @Mock
    private UserProfileMediaService userProfileMediaService;

    @Mock
    private AdminService adminService;

    @Mock
    private UserReadinessService userReadinessService;

    @Mock
    private UserLocaleService userLocaleService;

    @Mock
    private UserOwnerCbuService userOwnerCbuService;

    private InMemoryPasswordResetCodeDao passwordResetCodes;

    private UserServiceImpl userService;

    @BeforeEach
    public void setUp() {
        final UserValidationPolicy validationPolicy =
                UserValidationPolicy.fromValidatedConfiguration(8, 72, 50, 50, 20, 500, "^[0-9+]+$");
        passwordResetCodes = new InMemoryPasswordResetCodeDao();
        final PasswordResetService passwordResetService = new PasswordResetServiceImpl(
                passwordResetCodes,
                emailService,
                passwordEncoder,
                validationPolicy,
                VerificationCodePolicy.fromValidatedConfiguration(6, 5),
                Mockito.mock(UserService.class),
                userLocaleService,
                InMemoryOtpAttempts.limiter(8, Duration.ofMinutes(15)),
                new OtpCodeDigest("unit-test-otp-pepper-at-least-32-bytes".getBytes(StandardCharsets.UTF_8)),
                Clock.systemUTC());
        userService = new UserServiceImpl(
                userDao,
                emailService,
                passwordEncoder,
                validationPolicy,
                emailVerificationService,
                carService,
                userProfileMediaService,
                adminService,
                userReadinessService,
                userLocaleService,
                userOwnerCbuService,
                passwordResetService,
                Clock.systemUTC());
    }

    @Test
    public void testGetUserByIdWhenUserExists() {
        // 1. Arrange
        final User user = User.identities(1L, "test@test.com", "TestName", "TestSurname");
        Mockito.when(userDao.getUserById(1L)).thenReturn(Optional.of(user));

        // 2. Execute
        final Optional<User> result = userService.getUserById(1L);

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertEquals(user, result.get());
        Assertions.assertEquals(1L, result.get().getId());
        Assertions.assertEquals("test@test.com", result.get().getEmail());
        Assertions.assertEquals("TestName", result.get().getForename());
        Assertions.assertEquals("TestSurname", result.get().getSurname());
    }

    @Test
    public void testPatchUserRejectsADeletedAccount() {
        // 1. Arrange
        final User deleted = User.identities(1L, "gone@test.com", "Gone", "User");
        deleted.anonymize(OffsetDateTime.now(), "unusable-hash");
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(deleted));
        Mockito.when(userDao.findPasswordVersion(9L)).thenReturn(Optional.of(0));
        Mockito.when(userDao.findRolesForUser(9L)).thenReturn(List.of(UserRole.ADMIN));
        final UserPatchCommand patch = UserPatchCommand.builder().about("Still here").build();

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserDeletedException.class, () -> userService.patchUser(1L, patch, 9L, 0));
    }

    @Test
    public void testGetUserByIdWhenUserDoesNotExist() {
        // 1. Arrange
        Mockito.when(userDao.getUserById(1L)).thenReturn(Optional.empty());

        // 2. Execute
        final Optional<User> result = userService.getUserById(1L);

        // 3. Assert
        Assertions.assertFalse(result.isPresent());
    }

    @Test
    public void testRegisterUserWhenUserDoesNotExist() {
        // 1. Arrange
        final User user = User.builder()
                .id(1L)
                .email("test@test.com")
                .forename("TestName")
                .surname("TestSurname")
                .passwordHash("ENC")
                .emailValidated(false)
                .build();
        Mockito.when(userDao.findByEmail("test@test.com")).thenReturn(Optional.empty());
        Mockito.when(passwordEncoder.encode("password12")).thenReturn("ENC");
        Mockito.when(userDao.createUser(Mockito.eq("test@test.com"), Mockito.eq("TestName"), Mockito.eq("TestSurname"), Mockito.eq("ENC")))
                .thenReturn(user);

        // 2. Execute
        final User result = userService.registerUser(
                "  Test@Test.COM ", "TestName", "TestSurname", "password12", "password12");

        // 3. Assert
        Assertions.assertNotNull(result);
        Assertions.assertEquals(1L, result.getId());
        Assertions.assertEquals("test@test.com", result.getEmail());
        Assertions.assertEquals("TestName", result.getForename());
        Assertions.assertEquals("TestSurname", result.getSurname());
    }

    @Test
    public void testRegisterUserWhenUserAlreadyExists() {
        // 1. Arrange
        final User existing = User.identities(1L, "test@test.com", "TestName", "TestSurname");
        Mockito.when(userDao.findByEmail("test@test.com")).thenReturn(Optional.of(existing));

        // 2. Execute and 3. Assert
        final EmailAlreadyExistsException thrown = Assertions.assertThrows(EmailAlreadyExistsException.class,
                () -> userService.registerUser(
                        "  TEST@Test.com ", "TestNameDifferent", "TestSurnameDifferent", "password12", "password12"));
        Assertions.assertEquals(MessageKeys.USER_EMAIL_ALREADY_EXISTS, thrown.getMessageCode());
    }

    @Test
    public void testRegisterUserThatLosesTheRaceForTheEmailKeepsTheCause() {
        // 1. Arrange
        final DataIntegrityViolationException collision = new DataIntegrityViolationException("users email unique");
        Mockito.when(passwordEncoder.encode("password12")).thenReturn("ENC");
        Mockito.when(userDao.createUser("test@test.com", "TestName", "TestSurname", "ENC"))
                .thenThrow(collision);

        // 2. Execute
        final EmailAlreadyExistsException thrown = Assertions.assertThrows(EmailAlreadyExistsException.class,
                () -> userService.registerUser(
                        "test@test.com", "TestName", "TestSurname", "password12", "password12"));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.USER_EMAIL_ALREADY_EXISTS, thrown.getMessageCode());
        Assertions.assertSame(collision, thrown.getCause());
    }

    // NOTE: no happy-path test for updateDisplayName/updatePhoneNumber/updateBirthDate/updateAbout/
    // promoteToAdmin: those methods are void and delegate the write to UserDao without mutating the
    // loaded entity or returning anything, so the success path has nothing to assert without
    // checking interactions. Only the guard (exception) paths are testable here.

    @Test
    public void testUpdateDisplayNameUserMissingThrows() {
        // 1. Arrange
        Mockito.when(userDao.getUserById(99L)).thenReturn(Optional.empty());

        Assertions.assertThrows(UserNotFoundException.class,
                () -> userService.updateDisplayName(99L, "X", "Y"));
    }

    @Test
    public void testUpdateBirthDateFutureThrows() {
        // 1. Arrange
        final User user = User.identities(1L, "u@mail.com", "A", "B");
        Mockito.when(userDao.getUserById(1L)).thenReturn(Optional.of(user));
        final LocalDate future = LocalDate.now(AppTimezone.WALL_ZONE).plusDays(1);

        // 2. Execute and 3. Assert
        final InvalidProfileBirthDateException thrown = Assertions.assertThrows(InvalidProfileBirthDateException.class,
                () -> userService.updateBirthDate(1L, future));
        Assertions.assertEquals(MessageKeys.USER_PROFILE_BIRTH_DATE_FUTURE, thrown.getMessageCode());

    }

    @Test
    public void testUpdatePhoneNumberInvalidPhoneThrows() {
        // 1. Arrange
        final User user = User.identities(1L, "u@mail.com", "A", "B");
        Mockito.when(userDao.getUserById(1L)).thenReturn(Optional.of(user));

        // 2. Execute and 3. Assert
        final InvalidProfilePhoneException thrown = Assertions.assertThrows(InvalidProfilePhoneException.class,
                () -> userService.updatePhoneNumber(1L, "12a34"));
        Assertions.assertEquals(MessageKeys.USER_PROFILE_PHONE_INVALID, thrown.getMessageCode());
    }

    @Test
    public void testUpdateAboutWhenTooLongThrows() {
        final User user = User.identities(1L, "u@mail.com", "A", "B");
        Mockito.when(userDao.getUserById(1L)).thenReturn(Optional.of(user));
        final String tooLong = "a".repeat(501);

        final InvalidUserFieldLengthException thrown = Assertions.assertThrows(InvalidUserFieldLengthException.class,
                () -> userService.updateAbout(1L, tooLong));
        Assertions.assertEquals(MessageKeys.USER_PROFILE_ABOUT_TOO_LONG, thrown.getMessageCode());
    }


    @Test
    public void testUpdatePhoneNumberUserMissingThrows() {
        // 1. Arrange
        Mockito.when(userDao.getUserById(99L)).thenReturn(Optional.empty());

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> userService.updatePhoneNumber(99L, "+1"));
    }

    @Test
    public void testUpdateBirthDateUserMissingThrows() {
        // 1. Arrange
        Mockito.when(userDao.getUserById(99L)).thenReturn(Optional.empty());

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> userService.updateBirthDate(99L, LocalDate.of(2000, 1, 1)));
    }

    @Test
    public void testHasUploadedLicenseAndIdentityWhenBothPresentReturnsTrue() {
        final User user = User.builder()
                .id(1L)
                .email("a@test.com")
                .forename("A")
                .surname("B")
                .licenseFile(Mockito.mock(StoredFile.class))
                .identityFile(Mockito.mock(StoredFile.class))
                .build();
        Mockito.when(userReadinessService.hasUploadedLicenseAndIdentity(user)).thenReturn(true);

        Assertions.assertTrue(userService.hasUploadedLicenseAndIdentity(user));
    }

    @Test
    public void testHasUploadedLicenseAndIdentityWhenIdentityMissingReturnsFalse() {
        final User user = User.builder()
                .id(1L)
                .email("a@test.com")
                .forename("A")
                .surname("B")
                .licenseFile(Mockito.mock(StoredFile.class))
                .build();
        Mockito.when(userReadinessService.hasUploadedLicenseAndIdentity(user)).thenReturn(false);

        Assertions.assertFalse(userService.hasUploadedLicenseAndIdentity(user));
    }

    @Test
    public void testPromoteToAdminThrowsWhenActorNotAdmin() {
        // 1. Arrange
        final User granting = User.builder()
                .id(10L)
                .email("admin@test.com")
                .forename("Grant")
                .surname("Admin")
                .userRole(UserRole.USER)
                .build();
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(granting));

        // 2. Execute and 3. Assert
        final AdminPromoterNotAdminException thrown = Assertions.assertThrows(
                AdminPromoterNotAdminException.class,
                () -> userService.promoteToAdmin(20L, 10L));
        Assertions.assertEquals(MessageKeys.ADMIN_PROMOTE_NOT_ADMIN, thrown.getMessageCode());
    }

    @Test
    public void testDemoteFromAdminRejectsTheAdminDemotingThemself() {
        // 1. Arrange
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(admin(10L, null)));

        // 2. Act / 3. Assert
        Assertions.assertThrows(AdminCannotDemoteSelfException.class, () -> userService.demoteFromAdmin(10L, 10L));
    }

    @Test
    public void testDemoteFromAdminRejectsDemotingTheAdminWhoGrantedTheRole() {
        // 1. Arrange — admin 20 was made admin by admin 10
        Mockito.when(userDao.getUserById(20L)).thenReturn(Optional.of(admin(20L, 10L)));
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(admin(10L, null)));

        // 2. Act / 3. Assert
        Assertions.assertThrows(
                AdminCannotDemoteGrantorException.class, () -> userService.demoteFromAdmin(10L, 20L));
    }

    @Test
    public void testIsLastAdminWhenNoOtherAdminIsLeft() {
        // 1. Arrange
        Mockito.when(userDao.findRolesForUser(10L)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(userDao.countAdmins()).thenReturn(1L);

        // 2. Act / 3. Assert
        Assertions.assertTrue(userService.isLastAdmin(10L));
    }

    @Test
    public void testIsNotLastAdminWhileAnotherAdminIsLeft() {
        // 1. Arrange
        Mockito.when(userDao.findRolesForUser(10L)).thenReturn(List.of(UserRole.ADMIN));
        Mockito.when(userDao.countAdmins()).thenReturn(2L);

        // 2. Act / 3. Assert
        Assertions.assertFalse(userService.isLastAdmin(10L));
    }

    @Test
    public void testARegularUserIsNotTheLastAdmin() {
        // 1. Arrange
        Mockito.when(userDao.findRolesForUser(10L)).thenReturn(List.of(UserRole.USER));

        // 2. Act / 3. Assert
        Assertions.assertFalse(userService.isLastAdmin(10L));
    }

    private static User admin(final long id, final Long grantedBy) {
        return User.builder()
                .id(id)
                .email("admin" + id + "@test.com")
                .forename("Ad")
                .surname("Min")
                .userRole(UserRole.ADMIN)
                .roleAssignedBy(grantedBy)
                .build();
    }

    @Test
    public void testPromoteToAdminThrowsWhenTargetAlreadyAdmin() {
        // 1. Arrange
        final User granting = User.builder()
                .id(10L)
                .email("admin@test.com")
                .forename("Grant")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .build();
        final User target = User.builder()
                .id(20L)
                .email("user@test.com")
                .forename("Tar")
                .surname("Get")
                .userRole(UserRole.ADMIN)
                .build();
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(granting));
        Mockito.when(userDao.getUserById(20L)).thenReturn(Optional.of(target));

        // 2. Execute and 3. Assert
        final UserAlreadyAdminException thrown = Assertions.assertThrows(
                UserAlreadyAdminException.class,
                () -> userService.promoteToAdmin(20L, 10L));
        Assertions.assertEquals(MessageKeys.ADMIN_PROMOTE_ALREADY_ADMIN, thrown.getMessageCode());
    }

    @Test
    public void testPromoteToAdminThrowsWhenTargetMissing() {
        // 1. Arrange
        final User granting = User.builder()
                .id(10L)
                .email("admin@test.com")
                .forename("Grant")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .build();
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(granting));
        Mockito.when(userDao.getUserById(20L)).thenReturn(Optional.empty());

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> userService.promoteToAdmin(20L, 10L));
    }

    @Test
    public void testPromoteToAdminThrowsWhenActorMissing() {
        // 1. Arrange
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.empty());

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> userService.promoteToAdmin(20L, 10L));
    }

    @Test
    public void testCreateAdminUserWithEncodedPasswordSucceedsWhenActorIsAdmin() {
        // 1. Arrange
        final User granting = User.builder()
                .id(10L)
                .email("admin@test.com")
                .forename("Grant")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .build();
        final User created = User.builder()
                .id(99L)
                .email("newadmin@test.com")
                .forename("New")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .roleAssignedBy(10L)
                .emailValidated(true)
                .build();
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(granting));
        Mockito.when(userDao.findByEmail("newadmin@test.com")).thenReturn(Optional.empty());
        Mockito.when(userDao.createUser(
                        Mockito.eq("newadmin@test.com"),
                        Mockito.eq("New"),
                        Mockito.eq("Admin"),
                        Mockito.eq("HASH"),
                        Mockito.eq(UserRole.ADMIN),
                        Mockito.eq(true),
                        Mockito.eq(10L)))
                .thenReturn(created);

        // 2. Execute
        final User result = userService.createAdminUserWithEncodedPassword(
                "newadmin@test.com", "New", "Admin", "HASH", 10L);

        // 3. Assert
        Assertions.assertNotNull(result);
        Assertions.assertEquals(99L, result.getId());
        Assertions.assertEquals(UserRole.ADMIN, result.getUserRole());
        Assertions.assertEquals(10L, result.getRoleAssignedBy().orElse(null));
    }

    @Test
    public void testCreateAdminUserWithEncodedPasswordThrowsWhenEmailAlreadyExists() {
        // 1. Arrange
        final User granting = User.builder()
                .id(10L)
                .email("admin@test.com")
                .forename("Grant")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .build();
        final User existing = User.builder()
                .id(55L)
                .email("newadmin@test.com")
                .forename("Existing")
                .surname("User")
                .userRole(UserRole.USER)
                .build();
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(granting));
        Mockito.when(userDao.findByEmail("newadmin@test.com")).thenReturn(Optional.of(existing));

        // 2. Execute and 3. Assert
        Assertions.assertThrows(EmailAlreadyExistsException.class,
                () -> userService.createAdminUserWithEncodedPassword(
                        "newadmin@test.com", "New", "Admin", "HASH", 10L));
    }

    @Test
    public void testCreateAdminUserWithEncodedPasswordThrowsWhenActorMissing() {
        // 1. Arrange
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.empty());

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserNotFoundException.class,
                () -> userService.createAdminUserWithEncodedPassword(
                        "x@test.com", "X", "Y", "HASH", 10L));
    }

    @Test
    public void testCreateAdminUserWithEncodedPasswordThrowsWhenActorNotAdmin() {
        // 1. Arrange
        final User granting = User.builder()
                .id(10L)
                .email("notadmin@test.com")
                .forename("Not")
                .surname("Admin")
                .userRole(UserRole.USER)
                .build();
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(granting));

        // 2. Execute and 3. Assert
        final AdminPromoterNotAdminException thrown = Assertions.assertThrows(
                AdminPromoterNotAdminException.class,
                () -> userService.createAdminUserWithEncodedPassword(
                        "x@test.com", "X", "Y", "HASH", 10L));
        Assertions.assertEquals(MessageKeys.ADMIN_PROMOTE_NOT_ADMIN, thrown.getMessageCode());
    }

    @Test
    public void testCreateAdminUserWithEncodedPasswordThrowsWhenActorIsDeleted() {
        // 1. Arrange
        final User granting = User.builder()
                .id(10L)
                .email("admin@test.com")
                .forename("Grant")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .build();
        granting.anonymize(OffsetDateTime.parse("2026-01-01T12:00:00Z"), "unusable-hash");
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(granting));

        // 2. Execute and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class,
                () -> userService.createAdminUserWithEncodedPassword(
                        "x@test.com", "X", "Y", "HASH", 10L));
    }

    @Test
    public void testCreateAdminUserWithEncodedPasswordReturnsAdminFromDao() {
        // 1. Arrange
        final User granting = User.builder()
                .id(10L)
                .email("admin@test.com")
                .forename("Grant")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .build();
        final User created = User.builder()
                .id(99L)
                .email("newadmin@test.com")
                .forename("New")
                .surname("Admin")
                .userRole(UserRole.ADMIN)
                .roleAssignedBy(10L)
                .emailValidated(true)
                .build();
        Mockito.when(userDao.getUserById(10L)).thenReturn(Optional.of(granting));
        Mockito.when(userDao.findByEmail("newadmin@test.com")).thenReturn(Optional.empty());
        Mockito.when(userDao.createUser(
                        Mockito.eq("newadmin@test.com"),
                        Mockito.eq("New"),
                        Mockito.eq("Admin"),
                        Mockito.eq("HASH"),
                        Mockito.eq(UserRole.ADMIN),
                        Mockito.eq(true),
                        Mockito.eq(10L)))
                .thenReturn(created);

        // 2. Execute
        final User result = userService.createAdminUserWithEncodedPassword(
                "newadmin@test.com", "New", "Admin", "HASH", 10L);

        // 3. Assert: returned user reflects DAO output (admin role, pre-verified email, grantor recorded)
        Assertions.assertEquals(99L, result.getId());
        Assertions.assertEquals(UserRole.ADMIN, result.getUserRole());
        Assertions.assertEquals(10L, result.getRoleAssignedBy().orElse(null));
        Assertions.assertTrue(result.getEmailValidated().orElse(false));
    }

    @Test
    public void testPatchUserReadsTheUserAfterTakingItsLock() {
        // 1. Arrange: the lock refreshes the row, so a user read before it would be the stale one
        final User stale = User.identities(1L, "a@test.com", "Ada", "Old");
        final User refreshed = User.identities(1L, "a@test.com", "Ada", "Changed");
        final AtomicBoolean locked = new AtomicBoolean();
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenAnswer(invocation -> {
            locked.set(true);
            return Optional.of(refreshed);
        });
        Mockito.when(userDao.getUserById(1L)).thenAnswer(
                invocation -> Optional.of(locked.get() ? refreshed : stale));
        Mockito.doAnswer(invocation -> {
            refreshed.setForename(invocation.getArgument(1));
            refreshed.setSurname(invocation.getArgument(2));
            return null;
        }).when(userDao).updateUserName(1L, "Grace", "Changed");
        final UserPatchCommand patch = UserPatchCommand.builder().forename("Grace").build();

        // 2. Execute
        userService.patchUser(1L, patch, 1L, 0);

        // 3. Assert
        Assertions.assertEquals("Grace", refreshed.getForename());
        Assertions.assertEquals("Changed", refreshed.getSurname());
    }

    @Test
    public void testPatchUserRejectsASessionOlderThanTheUsersPassword() {
        // 1. Arrange: the password was reset while this request waited for the row
        final User reset = User.builder()
                .id(1L).email("a@test.com").forename("A").surname("A").passwordVersion(4).build();
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(reset));
        final UserPatchCommand patch = UserPatchCommand.builder().about("Stolen").build();

        // 2. Execute and 3. Assert
        Assertions.assertThrows(SessionRevokedException.class, () -> userService.patchUser(1L, patch, 1L, 3));
    }

    @Test
    public void testPatchUserRejectsASessionOlderThanTheAdminsPassword() {
        // 1. Arrange
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(User.identities(1L, "a@test.com", "A", "A")));
        Mockito.when(userDao.findPasswordVersion(9L)).thenReturn(Optional.of(4));
        final UserPatchCommand patch = UserPatchCommand.builder().role("admin").build();

        // 2. Execute and 3. Assert
        Assertions.assertThrows(SessionRevokedException.class, () -> userService.patchUser(1L, patch, 9L, 3));
    }

    @Test
    public void testPatchUserRejectsAnotherUsersPasswordChange() {
        // 1. Arrange
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(User.identities(1L, "a@test.com", "A", "A")));
        final UserPatchCommand patch = UserPatchCommand.builder()
                .passwordChange("current-pass", "brand-new-pass", "brand-new-pass")
                .build();
        Mockito.when(userDao.findPasswordVersion(2L)).thenReturn(Optional.of(0));

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserForbiddenException.class, () -> userService.patchUser(1L, patch, 2L, 0));
    }

    @Test
    public void testPatchUserRejectsAnAdminChangingAnotherUsersPassword() {
        // 1. Arrange
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(User.identities(1L, "a@test.com", "A", "A")));
        Mockito.when(userDao.findPasswordVersion(9L)).thenReturn(Optional.of(0));
        Mockito.when(userDao.findRolesForUser(9L)).thenReturn(List.of(UserRole.ADMIN));
        final UserPatchCommand patch = UserPatchCommand.builder()
                .about("Moderated")
                .passwordChange("current-pass", "brand-new-pass", "brand-new-pass")
                .build();

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserForbiddenException.class, () -> userService.patchUser(1L, patch, 9L, 0));
    }

    @Test
    public void testPatchUserRejectsAdminFieldsFromAUserBeforeThePassword() {
        // 1. Arrange
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(User.identities(1L, "a@test.com", "A", "A")));
        Mockito.when(userDao.findRolesForUser(1L)).thenReturn(List.of(UserRole.USER));
        final UserPatchCommand patch = UserPatchCommand.builder()
                .role("admin")
                .passwordChange("current-pass", "brand-new-pass", "brand-new-pass")
                .build();

        // 2. Execute and 3. Assert
        Assertions.assertThrows(AdminPromoterNotAdminException.class, () -> userService.patchUser(1L, patch, 1L, 0));
    }

    @Test
    public void testPatchUserRejectsAWrongCurrentPassword() {
        // 1. Arrange
        final User user = User.builder()
                .id(1L)
                .email("a@test.com")
                .forename("A")
                .surname("A")
                .passwordHash("ENC")
                .build();
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(user));
        Mockito.when(userDao.findByEmailForAuthentication("a@test.com")).thenReturn(Optional.of(user));
        Mockito.when(passwordEncoder.matches("wrong-pass", "ENC")).thenReturn(false);
        passwordResetCodes.seedCode(1L, "0123456789abcdef0123456789abcdef", "RESET-DIGEST", Instant.now().plus(Duration.ofMinutes(5)));
        final UserPatchCommand patch = UserPatchCommand.builder()
                .passwordChange("wrong-pass", "brand-new-pass", "brand-new-pass")
                .build();

        // 2. Execute and 3. Assert
        Assertions.assertThrows(IncorrectCurrentPasswordException.class, () -> userService.patchUser(1L, patch, 1L, 0));
        Assertions.assertEquals(Optional.of("RESET-DIGEST"), passwordResetCodes.storedCodeFor(1L),
                "a rejected password change must keep the user's reset code");
    }

    @Test
    public void testPatchUserPasswordChangeDiscardsTheUsersResetCodes() {
        // 1. Arrange
        final User user = User.builder()
                .id(1L)
                .email("a@test.com")
                .forename("A")
                .surname("A")
                .passwordHash("ENC")
                .build();
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(user));
        Mockito.when(userDao.findByEmailForAuthentication("a@test.com")).thenReturn(Optional.of(user));
        Mockito.when(passwordEncoder.matches("current-pass", "ENC")).thenReturn(true);
        Mockito.when(passwordEncoder.encode("brand-new-pass")).thenReturn("NEW-ENC");
        passwordResetCodes.seedCode(1L, "0123456789abcdef0123456789abcdef", "RESET-DIGEST", Instant.now().plus(Duration.ofMinutes(5)));
        final UserPatchCommand patch = UserPatchCommand.builder()
                .passwordChange("current-pass", "brand-new-pass", "brand-new-pass")
                .build();

        // 2. Execute
        userService.patchUser(1L, patch, 1L, 0);

        // 3. Assert
        Assertions.assertTrue(passwordResetCodes.storedCodeFor(1L).isEmpty(),
                "a reset code requested before the change must not outlive the new password");
    }

    @ParameterizedTest
    @MethodSource("unacceptablePasswords")
    public void testRegisterUserRejectsAnUnacceptablePassword(final String password, final String expectedCode) {
        // 1. Arrange
        Mockito.when(userDao.findByEmail("a@test.com")).thenReturn(Optional.empty());

        // 2. Execute
        final RegistrationPasswordException thrown = Assertions.assertThrows(RegistrationPasswordException.class,
                () -> userService.registerUser("a@test.com", "A", "A", password, password));

        // 3. Assert
        Assertions.assertEquals(expectedCode, thrown.getMessageCode());
    }

    @ParameterizedTest
    @MethodSource("unacceptablePasswords")
    public void testPatchUserRejectsAnUnacceptableNewPassword(final String password, final String expectedCode) {
        // 1. Arrange
        final User user = User.builder()
                .id(1L)
                .email("a@test.com")
                .forename("A")
                .surname("A")
                .passwordHash("ENC")
                .build();
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.of(user));
        Mockito.when(userDao.findByEmailForAuthentication("a@test.com")).thenReturn(Optional.of(user));
        Mockito.when(passwordEncoder.matches("current-pass", "ENC")).thenReturn(true);
        final UserPatchCommand patch = UserPatchCommand.builder()
                .passwordChange("current-pass", password, password)
                .build();

        // 2. Execute
        final RegistrationPasswordException thrown = Assertions.assertThrows(RegistrationPasswordException.class,
                () -> userService.patchUser(1L, patch, 1L, 0));

        // 3. Assert
        Assertions.assertEquals(expectedCode, thrown.getMessageCode());
    }

    private static Stream<Arguments> unacceptablePasswords() {
        return Stream.of(
                Arguments.of(" ".repeat(10), MessageKeys.USER_REGISTRATION_PASSWORD_TOO_SHORT),
                Arguments.of("\u00e1".repeat(40), MessageKeys.USER_REGISTRATION_PASSWORD_TOO_LONG));
    }

    @Test
    public void testPatchUserOfAMissingUserIsNotFound() {
        // 1. Arrange
        Mockito.when(userDao.getUserByIdForUpdate(1L)).thenReturn(Optional.empty());
        final UserPatchCommand patch = UserPatchCommand.builder().about("Hello").build();

        // 2. Execute and 3. Assert
        Assertions.assertThrows(UserNotFoundException.class, () -> userService.patchUser(1L, patch, 2L, 0));
    }
}
