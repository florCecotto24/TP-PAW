package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.admin.AdminCannotBlockGrantorException;
import ar.edu.itba.paw.exception.admin.AdminCannotBlockSelfException;
import ar.edu.itba.paw.exception.admin.AdminCannotPauseAdminCarException;
import ar.edu.itba.paw.exception.admin.AdminCannotResumeOwnCarException;
import ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException;
import ar.edu.itba.paw.exception.admin.UserAlreadyAdminException;
import ar.edu.itba.paw.exception.car.CarAvailabilityNotFoundException;
import ar.edu.itba.paw.exception.car.CarAvailabilityNothingToWithdrawException;
import ar.edu.itba.paw.exception.car.CarLastPictureException;
import ar.edu.itba.paw.exception.car.CarNotAdminPausedException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarPictureNotFoundException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.car.CatalogEntryValidatedException;
import ar.edu.itba.paw.exception.car.FavoriteValidationException;
import ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException;
import ar.edu.itba.paw.exception.reservation.ReservationMessageException;
import ar.edu.itba.paw.exception.reservation.ReservationNotFoundException;
import ar.edu.itba.paw.exception.user.CBUNotFoundException;
import ar.edu.itba.paw.exception.car.DuplicatePlateException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.exception.user.EmailAlreadyExistsException;
import ar.edu.itba.paw.exception.user.PasswordResetCodeInvalidException;
import ar.edu.itba.paw.exception.user.UserDeletedException;
import ar.edu.itba.paw.exception.user.UserDeletionConflictException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.exception.user.VerificationCodeInvalidException;

class RydenExceptionHttpStatusTest {

    @Test
    void testNotFoundSubtypesMapTo404() {
        // 1.Arrange
        final UserNotFoundException userMissing = new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND);
        final CarNotFoundException carMissing = new CarNotFoundException(1L);

        // 2.Act
        final Response.Status userStatus = RydenExceptionHttpStatus.statusFor(userMissing);
        final Response.Status carStatus = RydenExceptionHttpStatus.statusFor(carMissing);

        // 3.Assert
        assertEquals(Response.Status.NOT_FOUND, userStatus);
        assertEquals(Response.Status.NOT_FOUND, carStatus);
    }

    @Test
    void testConflictSubtypesMapTo409() {
        // 1.Arrange
        final EmailAlreadyExistsException emailTaken =
                new EmailAlreadyExistsException(MessageKeys.USER_EMAIL_ALREADY_EXISTS);
        final DuplicatePlateException duplicatePlate = new DuplicatePlateException("ABC123");
        final ReservationConflictException overlap = new ReservationConflictException(
                MessageKeys.RESERVATION_CONFLICT_OVERLAP);

        // 2.Act
        final Response.Status emailStatus = RydenExceptionHttpStatus.statusFor(emailTaken);
        final Response.Status plateStatus = RydenExceptionHttpStatus.statusFor(duplicatePlate);
        final Response.Status overlapStatus = RydenExceptionHttpStatus.statusFor(overlap);

        // 3.Assert
        assertEquals(Response.Status.CONFLICT, emailStatus);
        assertEquals(Response.Status.CONFLICT, plateStatus);
        assertEquals(Response.Status.CONFLICT, overlapStatus);
    }

    @Test
    void testChangingADeletedUserMapsTo409() {
        // 1.Arrange
        final UserDeletedException deleted = new UserDeletedException();

        // 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(deleted);

        // 3.Assert
        assertEquals(Response.Status.CONFLICT, status);
    }

    @Test
    void testDeletingAUserWithActiveReservationsMapsTo409() {
        // 1.Arrange
        final UserDeletionConflictException activeReservations = new UserDeletionConflictException();

        // 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(activeReservations);

        // 3.Assert
        assertEquals(Response.Status.CONFLICT, status);
    }

    @Test
    void testOtpInvalidSubtypesMapTo401() {
        // 1.Arrange
        final VerificationCodeInvalidException verificationInvalid =
                new VerificationCodeInvalidException(MessageKeys.USER_VERIFICATION_CODE_INVALID);
        final PasswordResetCodeInvalidException resetInvalid =
                new PasswordResetCodeInvalidException(MessageKeys.USER_PASSWORD_RESET_CODE_INVALID);

        // 2.Act
        final Response.Status verificationStatus = RydenExceptionHttpStatus.statusFor(verificationInvalid);
        final Response.Status resetStatus = RydenExceptionHttpStatus.statusFor(resetInvalid);

        // 3.Assert
        assertEquals(Response.Status.UNAUTHORIZED, verificationStatus);
        assertEquals(Response.Status.UNAUTHORIZED, resetStatus);
    }

    @Test
    void testAMissingPictureIsNotFound() {
        // 1.Arrange
        final CarPictureNotFoundException missing = new CarPictureNotFoundException(1L);

        // 2.Act / 3.Assert
        assertEquals(Response.Status.NOT_FOUND, RydenExceptionHttpStatus.statusFor(missing));
    }

    @Test
    void testRemovingTheLastPhotoOfAnActiveCarIsAConflict() {
        // 1.Arrange
        final CarLastPictureException lastPhoto = new CarLastPictureException(1L);

        // 2.Act / 3.Assert
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(lastPhoto));
    }

    @Test
    void testRejectingAnApprovedCatalogEntryIsAConflict() {
        // 1.Arrange
        final CatalogEntryValidatedException approved = CatalogEntryValidatedException.brand();

        // 2.Act / 3.Assert
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(approved));
    }

    @Test
    void testAMissingReservationTargetIsNotFound() {
        // 1.Arrange
        final ReservationNotFoundException missing =
                new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND);

        // 2.Act / 3.Assert
        assertEquals(Response.Status.NOT_FOUND, RydenExceptionHttpStatus.statusFor(missing));
    }

    @Test
    void testAReservationActionTheCallerMayNotDoIsForbidden() {
        // 1.Arrange
        final ReservationAccessDeniedException blocked =
                ReservationAccessDeniedException.withCode(MessageKeys.RESERVATION_RIDER_BLOCKED);

        // 2.Act / 3.Assert
        assertEquals(Response.Status.FORBIDDEN, RydenExceptionHttpStatus.statusFor(blocked));
    }

    @Test
    void testAReservationStateConflictIsAConflict() {
        // 1.Arrange
        final ReservationConflictException closedChat =
                new ReservationConflictException(MessageKeys.RESERVATION_CHAT_NOT_AVAILABLE);

        // 2.Act / 3.Assert
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(closedChat));
    }

    @Test
    void testAnInvalidReservationRequestIsABadRequestWhateverItsKey() {
        // 1.Arrange
        final RiderReservationException invalidFile =
                new RiderReservationException(MessageKeys.RESERVATION_PAYMENT_RECEIPT_INVALID);

        // 2.Act / 3.Assert
        assertEquals(Response.Status.BAD_REQUEST, RydenExceptionHttpStatus.statusFor(invalidFile));
    }

    @Test
    void testAnInvalidChatMessageIsABadRequest() {
        // 1.Arrange
        final ReservationMessageException empty =
                new ReservationMessageException(MessageKeys.RESERVATION_CHAT_BODY_EMPTY);

        // 2.Act / 3.Assert
        assertEquals(Response.Status.BAD_REQUEST, RydenExceptionHttpStatus.statusFor(empty));
    }

    @Test
    void testAMissingAvailabilityPeriodIsNotFound() {
        // 1.Arrange
        final CarAvailabilityNotFoundException missing = new CarAvailabilityNotFoundException(1L);

        // 2.Act / 3.Assert
        assertEquals(Response.Status.NOT_FOUND, RydenExceptionHttpStatus.statusFor(missing));
    }

    @Test
    void testWithdrawingDaysThatAreNotOfferedIsAConflict() {
        // 1.Arrange
        final CarAvailabilityNothingToWithdrawException nothing = new CarAvailabilityNothingToWithdrawException();

        // 2.Act / 3.Assert
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(nothing));
    }

    @Test
    void testCarValidationCodesMapByMeaning() {
        // 1.Arrange / 2.Act / 3.Assert
        assertEquals(Response.Status.NOT_FOUND, statusOfCar(MessageKeys.CAR_NOT_FOUND));
        assertEquals(Response.Status.NOT_FOUND, statusOfCar(MessageKeys.CATALOG_BRAND_NOT_FOUND));
        assertEquals(Response.Status.FORBIDDEN, statusOfCar(MessageKeys.CAR_ACTIVATE_IDENTITY_REQUIRED));
        assertEquals(Response.Status.FORBIDDEN, statusOfCar(MessageKeys.CAR_MUTATION_OWNER_BLOCKED));
        assertEquals(Response.Status.CONFLICT, statusOfCar(MessageKeys.CAR_INVALID_STATUS_TRANSITION));
        assertEquals(Response.Status.CONFLICT, statusOfCar(MessageKeys.CAR_CREATE_MODEL_PENDING));
        assertEquals(Response.Status.CONFLICT, statusOfCar(MessageKeys.CAR_ACTIVATE_MODEL_REQUIRED));
        assertEquals(Response.Status.BAD_REQUEST, statusOfCar(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER));
    }

    @Test
    void testFavoriteCodesMapByMeaning() {
        // 1.Arrange / 2.Act / 3.Assert
        assertEquals(Response.Status.NOT_FOUND, RydenExceptionHttpStatus.statusFor(
                new FavoriteValidationException(MessageKeys.FAV_CAR_NOT_FOUND)));
        assertEquals(Response.Status.FORBIDDEN, RydenExceptionHttpStatus.statusFor(
                new FavoriteValidationException(MessageKeys.FAV_CAR_CANNOT_FAV_OWN)));
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(
                new FavoriteValidationException(MessageKeys.FAV_CAR_ALREADY_FAVORITED)));
    }

    @Test
    void testReviewCodesStillMapByMeaning() {
        // 1.Arrange / 2.Act / 3.Assert
        assertEquals(Response.Status.CONFLICT, statusOfRider(MessageKeys.REVIEW_NOT_ALLOWED));
        assertEquals(Response.Status.CONFLICT, statusOfRider(MessageKeys.REVIEW_ALREADY_SUBMITTED));
        assertEquals(Response.Status.BAD_REQUEST, statusOfRider(MessageKeys.REVIEW_RATING_INVALID));
    }

    @Test
    void testAdminExceptionsMapByMeaning() {
        // 1.Arrange / 2.Act / 3.Assert
        assertEquals(Response.Status.FORBIDDEN, RydenExceptionHttpStatus.statusFor(new AdminPromoterNotAdminException()));
        assertEquals(Response.Status.FORBIDDEN, RydenExceptionHttpStatus.statusFor(new AdminCannotResumeOwnCarException(1L)));
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(new UserAlreadyAdminException()));
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(new AdminCannotBlockSelfException()));
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(new AdminCannotBlockGrantorException()));
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(new AdminCannotPauseAdminCarException(1L)));
        assertEquals(Response.Status.CONFLICT, RydenExceptionHttpStatus.statusFor(new CarNotAdminPausedException(1L)));
    }

    @Test
    void testCbuNotFoundMapsToNotFound() {
        // 1.Arrange / 2.Act / 3.Assert
        assertEquals(Response.Status.NOT_FOUND, RydenExceptionHttpStatus.statusFor(new CBUNotFoundException(1L)));
    }

    private static Response.Status statusOfCar(final String code) {
        return RydenExceptionHttpStatus.statusFor(new CarValidationException(code));
    }

    private static Response.Status statusOfRider(final String code) {
        return RydenExceptionHttpStatus.statusFor(new RiderReservationException(code));
    }
}
