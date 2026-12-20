package ar.edu.itba.paw.services.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.LastAdminDeletionException;
import ar.edu.itba.paw.exception.user.UserDeletionConflictException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserDocumentType;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.car.FavCarService;
import ar.edu.itba.paw.services.reservation.ReservationService;

/**
 * Orchestrates the account deletion over the services that own each piece; it has no DAO of its own.
 */
@Service
public class UserAccountDeletionServiceImpl implements UserAccountDeletionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(UserAccountDeletionServiceImpl.class);

    private final UserService userService;
    private final CarService carService;
    private final ReservationService reservationService;
    private final FavCarService favCarService;
    private final UserProfileMediaService userProfileMediaService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final OtpAttemptLimiter otpAttemptLimiter;

    @Autowired
    public UserAccountDeletionServiceImpl(
            final UserService userService,
            final CarService carService,
            final ReservationService reservationService,
            final FavCarService favCarService,
            final UserProfileMediaService userProfileMediaService,
            final PasswordResetService passwordResetService,
            final EmailVerificationService emailVerificationService,
            final OtpAttemptLimiter otpAttemptLimiter) {
        this.userService = userService;
        this.carService = carService;
        this.reservationService = reservationService;
        this.favCarService = favCarService;
        this.userProfileMediaService = userProfileMediaService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.otpAttemptLimiter = otpAttemptLimiter;
    }

    @Override
    @Transactional
    public void deleteAccount(final long userId) {
        // The user row stays locked until commit: a second deletion of the same account waits here and then
        // finds it already deleted.
        final User user = userService.getUserByIdForUpdate(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        if (user.isDeleted()) {
            return;
        }
        if (userService.isLastAdmin(userId)) {
            throw new LastAdminDeletionException();
        }
        final String originalEmail = user.getEmail();
        // Cars go first: each one is locked, so a reservation being created on it commits before the check
        // below and makes it fail. A failed check rolls the cars back to their previous status.
        carService.deactivateAllCarsOfOwner(userId);
        if (reservationService.hasActiveReservationsOrPendingRefunds(userId)) {
            throw new UserDeletionConflictException();
        }
        favCarService.removeAllFavoritesOf(userId);
        // Files before the anonymization: each of these calls locks and re-reads the user row on its own.
        userProfileMediaService.clearProfilePicture(userId);
        userProfileMediaService.clearProfileDocument(userId, UserDocumentType.LICENSE);
        userProfileMediaService.clearProfileDocument(userId, UserDocumentType.IDENTITY);
        passwordResetService.discardCodesOf(userId);
        emailVerificationService.discardCodesOf(userId);
        userService.markDeleted(userId);
        // The attempt windows are keyed by the email, a personal datum.
        otpAttemptLimiter.clear(originalEmail);
        otpAttemptLimiter.clear(OtpAttemptLimiter.loginKey(originalEmail));
        otpAttemptLimiter.clear(OtpAttemptLimiter.issuanceKey(originalEmail));
        otpAttemptLimiter.clear(OtpAttemptLimiter.resetRequestKey(originalEmail));
        LOGGER.atInfo().addArgument(userId).log("Deleted and anonymized the account of user id={}");
    }
}
