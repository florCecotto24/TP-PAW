package ar.edu.itba.paw.services.user;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.exception.admin.AdminCannotBlockGrantorException;
import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.exception.user.LastAdminDeletionException;
import ar.edu.itba.paw.exception.user.UserDeletionConflictException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.models.util.format.DeletedAccountEmails;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.car.FavCarService;
import ar.edu.itba.paw.services.reservation.ReservationService;

@ExtendWith(MockitoExtension.class)
class UserAccountDeletionServiceImplTest {

    private static final long USER_ID = 7L;
    private static final String EMAIL = "leaving@test.com";
    private static final int MAX_FAILED_ATTEMPTS = 2;

    @Mock
    private UserService userService;

    @Mock
    private CarService carService;

    @Mock
    private ReservationService reservationService;

    @Mock
    private FavCarService favCarService;

    @Mock
    private UserProfileMediaService userProfileMediaService;

    @Mock
    private PasswordResetService passwordResetService;

    @Mock
    private EmailVerificationService emailVerificationService;

    private OtpAttemptLimiter otpAttemptLimiter;

    private UserAccountDeletionServiceImpl service;

    @BeforeEach
    void setUp() {
        otpAttemptLimiter = InMemoryOtpAttempts.limiter(MAX_FAILED_ATTEMPTS, Duration.ofMinutes(15));
        service = new UserAccountDeletionServiceImpl(
                userService,
                carService,
                reservationService,
                favCarService,
                userProfileMediaService,
                passwordResetService,
                emailVerificationService,
                otpAttemptLimiter);
    }

    @Test
    void testDeleteAccountThrowsNotFoundForAnUnknownUser() {
        // 1.Arrange
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(UserNotFoundException.class, () -> service.deleteAccount(USER_ID, USER_ID));
    }

    @Test
    void testDeleteAccountThrowsConflictWhileAReservationIsRunningOrARefundIsPending() {
        // 1.Arrange
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(liveUser()));
        Mockito.when(reservationService.hasActiveReservationsOrPendingRefunds(USER_ID)).thenReturn(true);

        // 2.Act / 3.Assert
        Assertions.assertThrows(UserDeletionConflictException.class, () -> service.deleteAccount(USER_ID, USER_ID));
    }

    @Test
    void testDeleteAccountRejectsTheLastAdmin() {
        // 1.Arrange
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(liveUser()));
        Mockito.when(userService.isLastAdmin(USER_ID)).thenReturn(true);

        // 2.Act / 3.Assert
        Assertions.assertThrows(LastAdminDeletionException.class, () -> service.deleteAccount(USER_ID, USER_ID));
    }

    @Test
    void testDeleteAccountOfAnAlreadyDeletedAccountDoesNothing() {
        // 1.Arrange — a second run would clear the OTP windows of the account's current (anonymized) email.
        final User deleted = liveUser();
        deleted.anonymize(OffsetDateTime.parse("2026-06-01T12:00:00Z"), "unusable-hash");
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(deleted));
        final String anonymizedEmail = DeletedAccountEmails.forUserId(USER_ID);
        for (int i = 0; i < MAX_FAILED_ATTEMPTS; i++) {
            otpAttemptLimiter.registerAttempt(anonymizedEmail);
        }

        // 2.Act
        service.deleteAccount(USER_ID, USER_ID);

        // 3.Assert — the window is still there: the deletion returned before doing anything.
        Assertions.assertThrows(
                OtpAttemptsExceededException.class, () -> otpAttemptLimiter.registerAttempt(anonymizedEmail));
    }

    @Test
    void testDeleteAccountClearsTheOtpAttemptWindowsOfTheOriginalEmail() {
        // 1.Arrange — the original address is locked out of OTP attempts and of code issuance.
        Mockito.when(userService.getUserByIdForUpdate(USER_ID)).thenReturn(Optional.of(liveUser()));
        Mockito.when(reservationService.hasActiveReservationsOrPendingRefunds(USER_ID)).thenReturn(false);
        for (int i = 0; i < MAX_FAILED_ATTEMPTS; i++) {
            otpAttemptLimiter.registerAttempt(EMAIL);
            otpAttemptLimiter.registerAttempt(OtpAttemptLimiter.issuanceKey(EMAIL));
            otpAttemptLimiter.registerResetRequest(EMAIL);
            otpAttemptLimiter.registerLoginAttempt(EMAIL);
        }

        // 2.Act
        service.deleteAccount(USER_ID, USER_ID);

        // 3.Assert — the windows were keyed by a personal datum: none is left.
        Assertions.assertDoesNotThrow(() -> otpAttemptLimiter.registerAttempt(EMAIL));
        Assertions.assertDoesNotThrow(() -> otpAttemptLimiter.registerAttempt(OtpAttemptLimiter.issuanceKey(EMAIL)));
        Assertions.assertDoesNotThrow(() -> otpAttemptLimiter.registerResetRequest(EMAIL));
        Assertions.assertDoesNotThrow(() -> otpAttemptLimiter.registerLoginAttempt(EMAIL));
    }

    @Test
    void testAdminCannotDeleteOwnGrantor() {
        // 1.Arrange
        final long grantorId = 10L;
        final long actingAdminId = 20L;
        final User grantor = User.builder().id(grantorId).email("grantor@test.com")
                .forename("Grant").surname("Or").userRole(UserRole.ADMIN).build();
        final User actingAdmin = User.builder().id(actingAdminId).email("acting@test.com")
                .forename("Act").surname("Ing").userRole(UserRole.ADMIN).roleAssignedBy(grantor).build();
        Mockito.when(userService.getUserByIdForUpdate(grantorId)).thenReturn(Optional.of(grantor));
        Mockito.when(userService.getUserById(actingAdminId)).thenReturn(Optional.of(actingAdmin));

        // 2.Act / 3.Assert
        Assertions.assertThrows(AdminCannotBlockGrantorException.class,
                () -> service.deleteAccount(grantorId, actingAdminId));
    }

    @Test
    void testAdminCanDeleteAnAdminTheyPromoted() {
        // 1.Arrange
        final long actingAdminId = 20L;
        final long promotedId = 30L;
        final User actingAdmin = User.builder().id(actingAdminId).email("acting@test.com")
                .forename("Act").surname("Ing").userRole(UserRole.ADMIN).build();
        final User promoted = User.builder().id(promotedId).email("promoted@test.com")
                .forename("Pro").surname("Moted").userRole(UserRole.ADMIN).roleAssignedBy(actingAdmin).build();
        Mockito.when(userService.getUserByIdForUpdate(promotedId)).thenReturn(Optional.of(promoted));
        Mockito.when(userService.getUserById(actingAdminId)).thenReturn(Optional.of(actingAdmin));

        // 2.Act / 3.Assert
        Assertions.assertDoesNotThrow(() -> service.deleteAccount(promotedId, actingAdminId));
    }

    @Test
    void testAdminDeletingUnknownUserThrowsNotFound() {
        // 1.Arrange
        Mockito.when(userService.getUserByIdForUpdate(99L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(UserNotFoundException.class, () -> service.deleteAccount(99L, USER_ID));
    }

    private static User liveUser() {
        return User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
    }
}
