package ar.edu.itba.paw.webapp.support;

import java.util.Map;

import javax.ws.rs.core.Response;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.RydenException;
import ar.edu.itba.paw.exception.admin.AdminCannotBlockGrantorException;
import ar.edu.itba.paw.exception.admin.AdminCannotBlockSelfException;
import ar.edu.itba.paw.exception.admin.AdminCannotDemoteGrantorException;
import ar.edu.itba.paw.exception.admin.AdminCannotDemoteSelfException;
import ar.edu.itba.paw.exception.admin.AdminCannotPauseAdminCarException;
import ar.edu.itba.paw.exception.admin.AdminPromoterNotAdminException;
import ar.edu.itba.paw.exception.admin.UserAlreadyAdminException;
import ar.edu.itba.paw.exception.car.CarBrandConflictException;
import ar.edu.itba.paw.exception.car.CarNotAdminPausedException;
import ar.edu.itba.paw.exception.car.CarValidationException;
import ar.edu.itba.paw.exception.car.CarBrandNotFoundException;
import ar.edu.itba.paw.exception.car.CarModelConflictException;
import ar.edu.itba.paw.exception.car.CarModelNotFoundException;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.car.CarPublishPrerequisitesMissingException;
import ar.edu.itba.paw.exception.car.CarHasActiveReservationsException;
import ar.edu.itba.paw.exception.car.CarStatusTransitionConflictException;
import ar.edu.itba.paw.exception.car.DuplicatePlateException;
import ar.edu.itba.paw.exception.car.FavoriteValidationException;
import ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException;
import ar.edu.itba.paw.exception.reservation.ReservationCancelNotAllowedException;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.reservation.ReservationMessageException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.exception.user.CBUNotFoundException;
import ar.edu.itba.paw.exception.user.EmailAlreadyExistsException;
import ar.edu.itba.paw.exception.user.OtpAttemptsExceededException;
import ar.edu.itba.paw.exception.user.PasswordResetCodeInvalidException;
import ar.edu.itba.paw.exception.user.SessionRevokedException;
import ar.edu.itba.paw.exception.user.UserDeletedException;
import ar.edu.itba.paw.exception.user.UserDeletionConflictException;
import ar.edu.itba.paw.exception.user.UserForbiddenException;
import ar.edu.itba.paw.exception.user.LastAdminDeletionException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.exception.user.VerificationCodeInvalidException;

/**
 * Maps domain {@link RydenException} subtypes to HTTP status codes for JAX-RS mappers.
 */
public final class RydenExceptionHttpStatus {

    private static final Map<String, Response.Status> BY_MESSAGE_CODE = Map.ofEntries(
            Map.entry(MessageKeys.CAR_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.CATALOG_BRAND_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.CATALOG_MODEL_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.CAR_AVAILABILITY_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.FAV_CAR_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.RESERVATION_CHAT_ATTACHMENT_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.RESERVATION_RIDER_USER_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.RESERVATION_PAYMENT_RECEIPT_NOT_FOUND, Response.Status.NOT_FOUND),
            Map.entry(MessageKeys.CAR_AVAILABILITY_NOT_OWNED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.CAR_ACTIVATE_CBU_REQUIRED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.CAR_ACTIVATE_IDENTITY_REQUIRED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.CAR_ACTIVATE_OWNER_BLOCKED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.CAR_PUBLISH_CBU_REQUIRED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.CAR_MUTATION_OWNER_BLOCKED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.FAV_CAR_CANNOT_FAV_OWN, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.RESERVATION_CHAT_NOT_PARTICIPANT, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.RESERVATION_OWNER_BLOCKED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.RESERVATION_RIDER_BLOCKED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.RESERVATION_RIDER_CANNOT_RESERVE_OWN_LISTING, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.RESERVATION_RIDER_DOCUMENTATION_REQUIRED, Response.Status.FORBIDDEN),
            Map.entry(MessageKeys.CAR_INVALID_STATUS_TRANSITION, Response.Status.CONFLICT),
            Map.entry(MessageKeys.CAR_CREATE_MODEL_PENDING, Response.Status.CONFLICT),
            Map.entry(MessageKeys.FAV_CAR_ALREADY_FAVORITED, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_CHAT_NOT_AVAILABLE, Response.Status.CONFLICT),
            Map.entry(MessageKeys.REVIEW_ALREADY_SUBMITTED, Response.Status.CONFLICT),
            Map.entry(MessageKeys.REVIEW_NOT_ALLOWED, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_PAYMENT_RECEIPT_CONFLICT, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_REFUND_RECEIPT_CONFLICT, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_PAYMENT_PROOF_DEADLINE_PASSED, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_PAYMENT_RECEIPT_REQUIRED, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_ACCEPT_NOT_PENDING, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_CAR_NOT_ACTIVE, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_EDIT_NOT_ALLOWED, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_MARK_RETURNED_NOT_ALLOWED, Response.Status.CONFLICT),
            Map.entry(MessageKeys.RESERVATION_OWNER_PAYMENT_DETAILS_UNAVAILABLE, Response.Status.CONFLICT));

    private RydenExceptionHttpStatus() {
    }

    public static Response.Status statusFor(final RydenException exception) {
        if (exception instanceof UserNotFoundException
                || exception instanceof CarBrandNotFoundException
                || exception instanceof CarModelNotFoundException
                || exception instanceof CarNotFoundException
                || exception instanceof CBUNotFoundException) {
            return Response.Status.NOT_FOUND;
        }
        if (exception instanceof EmailAlreadyExistsException
                || exception instanceof DuplicatePlateException
                || exception instanceof CarBrandConflictException
                || exception instanceof CarModelConflictException
                || exception instanceof CarStatusTransitionConflictException
                || exception instanceof CarHasActiveReservationsException
                || exception instanceof ReservationConflictException
                || exception instanceof ReservationCancelNotAllowedException
                || exception instanceof UserDeletedException
                || exception instanceof UserDeletionConflictException
                || exception instanceof CarNotAdminPausedException
                || exception instanceof UserAlreadyAdminException
                || exception instanceof AdminCannotBlockSelfException
                || exception instanceof AdminCannotBlockGrantorException
                || exception instanceof AdminCannotDemoteSelfException
                || exception instanceof AdminCannotDemoteGrantorException
                || exception instanceof LastAdminDeletionException
                || exception instanceof AdminCannotPauseAdminCarException) {
            return Response.Status.CONFLICT;
        }
        if (exception instanceof VerificationCodeInvalidException
                || exception instanceof PasswordResetCodeInvalidException
                || exception instanceof SessionRevokedException) {
            return Response.Status.UNAUTHORIZED;
        }
        if (exception instanceof OtpAttemptsExceededException) {
            return Response.Status.TOO_MANY_REQUESTS;
        }
        if (exception instanceof ReservationAccessDeniedException
                || exception instanceof CarPublishPrerequisitesMissingException
                || exception instanceof UserForbiddenException
                || exception instanceof AdminPromoterNotAdminException) {
            return Response.Status.FORBIDDEN;
        }
        if (exception instanceof CarValidationException
                || exception instanceof FavoriteValidationException
                || exception instanceof ReservationMessageException
                || exception instanceof RiderReservationException) {
            return BY_MESSAGE_CODE.getOrDefault(exception.getMessageCode(), Response.Status.BAD_REQUEST);
        }
        return Response.Status.BAD_REQUEST;
    }
}
