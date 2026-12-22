package ar.edu.itba.paw.services.review;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.exception.reservation.ReservationNotFoundException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.review.Review;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.util.media.ContentTypes;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.policy.ReviewValidationPolicy;
import ar.edu.itba.paw.persistence.review.ReviewDao;

import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.file.ImageService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.UserService;
/**
 * Uses only {@link ReviewDao} for review rows; mutations on {@code users.rating_as_*} and
 * {@code cars.rating_avg} are delegated to {@link UserService} and {@link CarService} so each
 * entity stays owned by its respective DAO.
 */
@Service
public class ReviewServiceImpl implements ReviewService {

    private static final int MIN_RATING = 1;
    private static final int MAX_RATING = 5;

    private final ReviewDao reviewDao;
    private final ReservationService reservationService;
    private final CarService carService;
    private final UserService userService;
    private final ImageService imageService;
    private final ReviewValidationPolicy reviewValidationPolicy;
    private final ReservationTimingPolicy reservationTimingPolicy;
    private final Clock clock;

    @Autowired
    public ReviewServiceImpl(
            final ReviewDao reviewDao,
            final ReservationService reservationService,
            final CarService carService,
            final UserService userService,
            final ImageService imageService,
            final ReviewValidationPolicy reviewValidationPolicy,
            final ReservationTimingPolicy reservationTimingPolicy,
            final Clock clock) {
        this.reviewDao = reviewDao;
        this.reservationService = reservationService;
        this.carService = carService;
        this.userService = userService;
        this.imageService = imageService;
        this.reviewValidationPolicy = reviewValidationPolicy;
        this.reservationTimingPolicy = reservationTimingPolicy;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Review> getPublicReviewEntities(final int page, final int pageSize) {
        return reviewDao.findPublicReviews(page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Review> getCarPublicReviewEntities(final long carId, final int page, final int pageSize) {
        carService.getCarById(carId).orElseThrow(() -> new CarNotFoundException(carId));
        return reviewDao.findPublicReviewsForCar(carId, page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Review> getReviewsForReservation(final long reservationId) {
        return reviewDao.findReviewsForReservation(reservationId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Review> getReservationReviewEntities(
            final long reservationId, final int page, final int pageSize) {
        return reviewDao.findReviewsForReservation(reservationId, page, pageSize);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Review> getReviewById(final long reviewId) {
        return reviewDao.findById(reviewId);
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal getAverageRatingForCounterparty(final long counterpartyUserId, final boolean counterpartyIsOwner) {
        return reviewDao.findAverageRatingForCounterparty(counterpartyUserId, counterpartyIsOwner)
                .orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> getAverageRatingsAsOwnerForUserIds(final Collection<Long> userIds) {
        return reviewDao.findAverageRatingsAsOwnerForUserIds(userIds);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> getAverageRatingsAsRiderForUserIds(final Collection<Long> userIds) {
        return reviewDao.findAverageRatingsAsRiderForUserIds(userIds);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Review> getReviewsReceivedByUserEntities(
            final long userId, final int page, final int pageSize) {
        userService.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
        return reviewDao.findReviewsReceivedByUser(userId, page, pageSize);
    }

    @Override
    @Transactional
    public Review submitParticipantReview(
            final long actorUserId,
            final long reservationId,
            final Integer rating,
            final String comment,
            final String imageName,
            final String imageContentType,
            final byte[] imageBytes) {
        final ReviewPhoto photo = new ReviewPhoto(imageName, imageContentType, imageBytes);
        if (reservationService.getOwnerReservationById(actorUserId, reservationId).isPresent()) {
            submitReview(false, actorUserId, reservationId, rating, comment, photo);
            return requireParticipantReview(reservationId, false);
        }
        if (reservationService.getRiderReservationById(actorUserId, reservationId).isPresent()) {
            submitReview(true, actorUserId, reservationId, rating, comment, photo);
            return requireParticipantReview(reservationId, true);
        }
        if (reservationService.getReservationById(reservationId).isEmpty()) {
            throw new ReservationNotFoundException(MessageKeys.RESERVATION_NOT_FOUND);
        }
        throw new RiderReservationException(MessageKeys.REVIEW_NOT_ALLOWED);
    }

    private Review requireParticipantReview(final long reservationId, final boolean madeByRider) {
        return getReviewsForReservation(reservationId).stream()
                .filter(review -> review.isMadeByRider() == madeByRider)
                .findFirst()
                .orElseThrow(() -> new RiderReservationException(MessageKeys.REVIEW_NOT_ALLOWED));
    }

    @Override
    @Transactional
    public void submitOwnerReviewOfRider(
            final long ownerUserId, final long reservationId, final Integer rating, final String comment) {
        submitReview(false, ownerUserId, reservationId, rating, comment, ReviewPhoto.NONE);
    }

    @Override
    @Transactional
    public void submitRiderReviewOfOwner(
            final long riderUserId, final long reservationId, final Integer rating, final String comment) {
        submitReview(true, riderUserId, reservationId, rating, comment, ReviewPhoto.NONE);
    }

    /**
     * Both directions of a review: the rider's, about the owner and the car, or the owner's, about the rider. Without
     * a rating it only records that this side skipped the review.
     */
    private void submitReview(
            final boolean madeByRider,
            final long authorUserId,
            final long reservationId,
            final Integer rating,
            final String comment,
            final ReviewPhoto photo) {
        final String storedComment = validatedComment(rating, comment);
        final Reservation reservation = (madeByRider
                ? reservationService.getRiderReservationById(authorUserId, reservationId)
                : reservationService.getOwnerReservationById(authorUserId, reservationId))
                .orElseThrow(() -> new RiderReservationException(MessageKeys.REVIEW_NOT_ALLOWED));
        requireRentalEnded(reservation, madeByRider);
        if (rating != null) {
            // A skip may run after the window: the scheduler records it then. Same rule as the SPA form gate.
            requireReviewWindowOpen(reservation, madeByRider);
        }
        if (reviewDao.existsReview(reservationId, madeByRider)) {
            throw new RiderReservationException(MessageKeys.REVIEW_ALREADY_SUBMITTED);
        }
        if (rating == null) {
            insertReviewCatchingDuplicate(reservationId, madeByRider, null, null, null);
            return;
        }
        final Long imageId = persistOptionalReviewImage(photo);
        // Before the insert, which share-locks the reservation and the car: a user goes before both.
        userService.getUserByIdForUpdate(madeByRider ? reservation.getCar().getOwnerId() : reservation.getRiderId());
        insertReviewCatchingDuplicate(reservationId, madeByRider, rating, storedComment, imageId);
        if (madeByRider) {
            refreshAggregatesAfterRiderReview(reservation);
        } else {
            refreshAggregatesAfterOwnerReview(reservation);
        }
    }

    /** The comment to store, or {@code null} when it is blank. */
    private String validatedComment(final Integer rating, final String comment) {
        final String trimmed = comment == null ? "" : comment.trim();
        if (rating == null) {
            if (!trimmed.isEmpty()) {
                throw new RiderReservationException(MessageKeys.REVIEW_RATING_REQUIRED_WHEN_COMMENT);
            }
            return null;
        }
        final int maxCommentLength = reviewValidationPolicy.getCommentMaxLength();
        if (trimmed.length() > maxCommentLength) {
            throw new RiderReservationException(MessageKeys.REVIEW_COMMENT_TOO_LONG, maxCommentLength);
        }
        if (rating < MIN_RATING || rating > MAX_RATING) {
            throw new RiderReservationException(MessageKeys.REVIEW_RATING_INVALID);
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** The rider reviews once the rental is over, and the owner once the car is back. */
    private void requireRentalEnded(final Reservation r, final boolean madeByRider) {
        final boolean reviewable = r.getStatus() != Reservation.Status.PENDING
                && !Reservation.isCancelledStatus(r.getStatus())
                && (madeByRider ? OffsetDateTime.now(clock).isAfter(r.getEndDate()) : r.isCarReturned());
        if (!reviewable) {
            throw new RiderReservationException(MessageKeys.REVIEW_NOT_ALLOWED);
        }
    }

    private void insertReviewCatchingDuplicate(
            final long reservationId,
            final boolean madeByRider,
            final Integer rating,
            final String comment,
            final Long imageId) {
        try {
            reviewDao.insertReview(reservationId, madeByRider, rating, comment, imageId);
        } catch (final DataIntegrityViolationException ex) {
            // Concurrent duplicate (UNIQUE reservation_id + made_by_rider). The transaction is already
            // aborted, so nothing else may run here; the rollback also discards the uploaded image.
            throw RiderReservationException.wrapping(ex, MessageKeys.REVIEW_ALREADY_SUBMITTED);
        }
    }

    /**
     * Rejects a rated review {@code review-auto-skip-days} after the rental ended: from {@code endDate} for the rider,
     * and from {@code carReturnedAt} for the owner ({@code endDate} on legacy rows without it).
     */
    private void requireReviewWindowOpen(final Reservation r, final boolean madeByRider) {
        final int days = reservationTimingPolicy.getReviewAutoSkipDays();
        if (days < 1) {
            return;
        }
        final OffsetDateTime windowStart =
                madeByRider ? r.getEndDate() : r.getCarReturnedAt().orElse(r.getEndDate());
        if (!OffsetDateTime.now(clock).isBefore(windowStart.plusDays(days))) {
            throw new RiderReservationException(MessageKeys.REVIEW_NOT_ALLOWED);
        }
    }

    /**
     * After an owner-side review (owner reviews rider): recompute only the rider's
     * {@code rating_as_rider}. Owner→rider scores must not touch {@code cars.rating_avg}. An omitted
     * review (no rating) does not change any average, so it neither calls this nor locks the user.
     */
    private void refreshAggregatesAfterOwnerReview(final Reservation r) {
        final BigDecimal riderAvg = reviewDao.findAverageRatingForCounterparty(r.getRiderId(), false)
                .orElse(null);
        userService.updateRatingAsRider(r.getRiderId(), riderAvg);
    }

    /**
     * After a rider-side review (rider reviews owner/car): recompute owner's average and the car
     * listing average ({@code cars.rating_avg} from rider→car reviews only).
     */
    private void refreshAggregatesAfterRiderReview(final Reservation r) {
        final long carId = r.getCarId();
        final long ownerId = r.getCar().getOwnerId();
        final BigDecimal ownerAvg = reviewDao.findAverageRatingForCounterparty(ownerId, true).orElse(null);
        userService.updateRatingAsOwner(ownerId, ownerAvg);
        final BigDecimal carAvg = reviewDao.findAverageRatingForCar(carId).orElse(null);
        carService.updateRatingAvg(carId, carAvg);
    }

    /**
     * Validates and persists the optional review image via {@link ImageService} (content type and
     * byte length are checked there, raising {@link ar.edu.itba.paw.exception.image.ImageValidationException}).
     * Returns {@code null} when no bytes are provided.
     */
    private Long persistOptionalReviewImage(final ReviewPhoto photo) {
        final byte[] bytes = photo.bytes();
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        final String name = photo.name();
        final String contentType = photo.contentType();
        final String safeName = name != null && !name.isBlank() ? name : "review";
        final String safeType = ContentTypes.orGeneric(contentType);
        final Image created = imageService.createImage(safeName, safeType, bytes);
        return created.getId();
    }

    /** The optional photo of a review, as uploaded. */
    private record ReviewPhoto(String name, String contentType, byte[] bytes) {

        private static final ReviewPhoto NONE = new ReviewPhoto(null, null, null);
    }
}
