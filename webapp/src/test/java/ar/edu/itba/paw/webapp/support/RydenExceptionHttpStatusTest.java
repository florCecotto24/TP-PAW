package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.stream.Stream;

import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;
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
import ar.edu.itba.paw.exception.car.DuplicatePlateException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.exception.user.EmailAlreadyExistsException;
import ar.edu.itba.paw.exception.user.PasswordResetCodeInvalidException;
import ar.edu.itba.paw.exception.user.ProfileDocumentMissingException;
import ar.edu.itba.paw.exception.user.UserDeletedException;
import ar.edu.itba.paw.exception.user.UserDeletionConflictException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.exception.user.VerificationCodeInvalidException;

class RydenExceptionHttpStatusTest {

    private static Stream<RydenException> missingUserAndCar() {
        return Stream.of(
                new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND),
                new CarNotFoundException(1L));
    }

    @ParameterizedTest
    @MethodSource("missingUserAndCar")
    void testNotFoundSubtypesMapTo404(final RydenException missing) {
        // 1.Arrange / 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(missing);

        // 3.Assert
        assertEquals(Response.Status.NOT_FOUND, status);
    }

    private static Stream<RydenException> takenEmailPlateAndDays() {
        return Stream.of(
                new EmailAlreadyExistsException(MessageKeys.USER_EMAIL_ALREADY_EXISTS),
                new DuplicatePlateException("ABC123"),
                new ReservationConflictException(MessageKeys.RESERVATION_CONFLICT_OVERLAP));
    }

    @ParameterizedTest
    @MethodSource("takenEmailPlateAndDays")
    void testConflictSubtypesMapTo409(final RydenException taken) {
        // 1.Arrange / 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(taken);

        // 3.Assert
        assertEquals(Response.Status.CONFLICT, status);
    }

    @Test
    void testValidatingADocumentThatIsMissingMapsTo409() {
        // 1.Arrange / 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(new ProfileDocumentMissingException());

        // 3.Assert
        assertEquals(Response.Status.CONFLICT, status);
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

    private static Stream<RydenException> invalidMailedCodes() {
        return Stream.of(
                new VerificationCodeInvalidException(MessageKeys.USER_VERIFICATION_CODE_INVALID),
                new PasswordResetCodeInvalidException(MessageKeys.USER_PASSWORD_RESET_CODE_INVALID));
    }

    @ParameterizedTest
    @MethodSource("invalidMailedCodes")
    void testOtpInvalidSubtypesMapTo401(final RydenException invalidCode) {
        // 1.Arrange / 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(invalidCode);

        // 3.Assert
        assertEquals(Response.Status.UNAUTHORIZED, status);
    }

    @Test
    void testAMissingPictureIsNotFound() {
        // 1.Arrange
        final CarPictureNotFoundException missing = new CarPictureNotFoundException();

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

    private static Stream<Arguments> carValidationCodes() {
        return Stream.of(
                Arguments.of(MessageKeys.CAR_NOT_FOUND, Response.Status.NOT_FOUND),
                Arguments.of(MessageKeys.CATALOG_BRAND_NOT_FOUND, Response.Status.NOT_FOUND),
                Arguments.of(MessageKeys.CAR_ACTIVATE_IDENTITY_REQUIRED, Response.Status.FORBIDDEN),
                Arguments.of(MessageKeys.CAR_MUTATION_OWNER_BLOCKED, Response.Status.FORBIDDEN),
                Arguments.of(MessageKeys.CAR_INVALID_STATUS_TRANSITION, Response.Status.CONFLICT),
                Arguments.of(MessageKeys.CAR_CREATE_MODEL_PENDING, Response.Status.CONFLICT),
                Arguments.of(MessageKeys.CAR_ACTIVATE_MODEL_REQUIRED, Response.Status.CONFLICT),
                Arguments.of(MessageKeys.CAR_AVAILABILITY_INVALID_ORDER, Response.Status.BAD_REQUEST));
    }

    @ParameterizedTest
    @MethodSource("carValidationCodes")
    void testCarValidationCodesMapByMeaning(final String code, final Response.Status expected) {
        // 1.Arrange
        final CarValidationException invalid = new CarValidationException(code);

        // 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(invalid);

        // 3.Assert
        assertEquals(expected, status);
    }

    private static Stream<Arguments> favoriteCodes() {
        return Stream.of(
                Arguments.of(MessageKeys.FAV_CAR_NOT_FOUND, Response.Status.NOT_FOUND),
                Arguments.of(MessageKeys.FAV_CAR_CANNOT_FAV_OWN, Response.Status.FORBIDDEN),
                Arguments.of(MessageKeys.FAV_CAR_ALREADY_FAVORITED, Response.Status.CONFLICT));
    }

    @ParameterizedTest
    @MethodSource("favoriteCodes")
    void testFavoriteCodesMapByMeaning(final String code, final Response.Status expected) {
        // 1.Arrange
        final FavoriteValidationException invalid = new FavoriteValidationException(code);

        // 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(invalid);

        // 3.Assert
        assertEquals(expected, status);
    }

    private static Stream<Arguments> reviewCodes() {
        return Stream.of(
                Arguments.of(MessageKeys.REVIEW_NOT_ALLOWED, Response.Status.CONFLICT),
                Arguments.of(MessageKeys.REVIEW_ALREADY_SUBMITTED, Response.Status.CONFLICT),
                Arguments.of(MessageKeys.REVIEW_RATING_INVALID, Response.Status.BAD_REQUEST));
    }

    @ParameterizedTest
    @MethodSource("reviewCodes")
    void testReviewCodesStillMapByMeaning(final String code, final Response.Status expected) {
        // 1.Arrange
        final RiderReservationException rejected = new RiderReservationException(code);

        // 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(rejected);

        // 3.Assert
        assertEquals(expected, status);
    }

    private static Stream<Arguments> adminExceptions() {
        return Stream.of(
                Arguments.of(new AdminPromoterNotAdminException(), Response.Status.FORBIDDEN),
                Arguments.of(new AdminCannotResumeOwnCarException(1L), Response.Status.FORBIDDEN),
                Arguments.of(new UserAlreadyAdminException(), Response.Status.CONFLICT),
                Arguments.of(new AdminCannotBlockSelfException(), Response.Status.CONFLICT),
                Arguments.of(new AdminCannotBlockGrantorException(), Response.Status.CONFLICT),
                Arguments.of(new AdminCannotPauseAdminCarException(1L), Response.Status.CONFLICT),
                Arguments.of(new CarNotAdminPausedException(1L), Response.Status.CONFLICT));
    }

    @ParameterizedTest
    @MethodSource("adminExceptions")
    void testAdminExceptionsMapByMeaning(final RydenException rejected, final Response.Status expected) {
        // 1.Arrange / 2.Act
        final Response.Status status = RydenExceptionHttpStatus.statusFor(rejected);

        // 3.Assert
        assertEquals(expected, status);
    }
}
