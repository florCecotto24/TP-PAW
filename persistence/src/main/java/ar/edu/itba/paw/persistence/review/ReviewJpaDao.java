package ar.edu.itba.paw.persistence.review;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.file.Image;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;
import ar.edu.itba.paw.models.domain.review.Review;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.review.ReviewDao;
import ar.edu.itba.paw.persistence.support.NativeRows;

@Transactional(readOnly = true)
@Repository
public class ReviewJpaDao implements ReviewDao {

    @PersistenceContext
    private EntityManager em;

    private final Clock clock;

    @Autowired
    public ReviewJpaDao(final Clock clock) {
        this.clock = clock;
    }

    @Override
    public boolean existsReview(final long reservationId, final boolean madeByRider) {
        final Long count = em.createQuery(
                        "SELECT COUNT(r) FROM Review r "
                                + "WHERE r.reservation.id = :reservationId AND r.madeByRider = :madeByRider",
                        Long.class)
                .setParameter("reservationId", reservationId)
                .setParameter("madeByRider", madeByRider)
                .getSingleResult();
        return count != null && count > 0;
    }

    @Override
    public Optional<Review> findById(final long reviewId) {
        return em.createQuery(
                        "SELECT r FROM Review r "
                                + "JOIN FETCH r.reservation res "
                                + "JOIN FETCH res.car c "
                                + "JOIN FETCH c.owner "
                                + "JOIN FETCH res.rider "
                                + "WHERE r.id = :reviewId",
                        Review.class)
                .setParameter("reviewId", reviewId)
                .getResultStream()
                .findFirst();
    }

    @Override
    public List<Review> findReviewsForReservation(final long reservationId) {
        return em.createQuery(
                        "SELECT r FROM Review r "
                                + "JOIN FETCH r.reservation res "
                                + "JOIN FETCH res.car c "
                                + "JOIN FETCH c.owner "
                                + "JOIN FETCH res.rider "
                                + "WHERE res.id = :reservationId",
                        Review.class)
                .setParameter("reservationId", reservationId)
                .getResultList();
    }

    @Override
    public Page<Review> findReviewsForReservation(
            final long reservationId, final int page, final int pageSize) {
        final Long total = em.createQuery(
                        "SELECT COUNT(r) FROM Review r WHERE r.reservation.id = :reservationId",
                        Long.class)
                .setParameter("reservationId", reservationId)
                .getSingleResult();

        final List<Number> idRows = NativeRows.numbers(em.createNativeQuery(
                        "SELECT r.id "
                                + "FROM reviews r "
                                + "WHERE r.reservation_id = :reservationId "
                                + "ORDER BY r.created_at DESC, r.id DESC "
                                + "LIMIT :limit OFFSET :offset")
                .setParameter("reservationId", reservationId)
                .setParameter("limit", pageSize)
                .setParameter("offset", page * pageSize));

        return loadPage(idRows, page, pageSize, total != null ? total : 0L);
    }

    @Override
    @Transactional
    public void insertReview(
            final long reservationId,
            final boolean madeByRider,
            final Integer rating,
            final String comment,
            final Long imageId) {
        // The Reservation is loaded (not getReference) because Review's builder derives the car
        // from it to preserve the (car_id, review) invariant in the entity itself; the car has
        // to be a usable association, not a proxy whose load would happen later. The Image, by
        // contrast, is a pure FK and stays as a proxy.
        final Reservation reservation = em.find(Reservation.class, reservationId);
        if (reservation == null) {
            return;
        }
        final Image imageRef = imageId == null ? null : em.getReference(Image.class, imageId);
        em.persist(Review.builder()
                .reservation(reservation)
                .madeByRider(madeByRider)
                .createdAt(OffsetDateTime.now(clock))
                .rating(rating)
                .comment(comment)
                .image(imageRef)
                .build());
        // Flush now so a unique-constraint violation surfaces here, inside the service's try/catch,
        // as a DataIntegrityViolationException (not later at commit as a 500).
        em.flush();
    }

    @Override
    public Page<Review> findPublicReviews(final int page, final int pageSize) {
        final Long total = em.createQuery(
                        "SELECT COUNT(r) FROM Review r WHERE r.rating IS NOT NULL", Long.class)
                .getSingleResult();

        final List<Number> idRows = NativeRows.numbers(em.createNativeQuery(
                        "SELECT r.id FROM reviews r "
                                + "WHERE r.rating IS NOT NULL "
                                + "ORDER BY r.created_at DESC, r.id DESC "
                                + "LIMIT :limit OFFSET :offset")
                .setParameter("limit", pageSize)
                .setParameter("offset", page * pageSize));

        return loadPage(idRows, page, pageSize, total != null ? total : 0L);
    }

    @Override
    public Page<Review> findPublicReviewsForCar(final long carId, final int page, final int pageSize) {
        final Long total = em.createQuery(
                        "SELECT COUNT(r) FROM Review r "
                                + "WHERE r.reservation.car.id = :carId AND r.madeByRider = true "
                                + "AND r.rating IS NOT NULL",
                        Long.class)
                .setParameter("carId", carId)
                .getSingleResult();

        final List<Number> idRows = NativeRows.numbers(em.createNativeQuery(
                        "SELECT r.id "
                                + "FROM reviews r "
                                + "JOIN reservations res ON res.id = r.reservation_id "
                                + "WHERE res.car_id = :carId AND r.made_by_rider = TRUE "
                                + "AND r.rating IS NOT NULL "
                                + "ORDER BY r.created_at DESC, r.id DESC "
                                + "LIMIT :limit OFFSET :offset")
                .setParameter("carId", carId)
                .setParameter("limit", pageSize)
                .setParameter("offset", page * pageSize));

        return loadPage(idRows, page, pageSize, total != null ? total : 0L);
    }

    @Override
    public Optional<BigDecimal> findAverageRatingForCar(final long carId) {
        return averageRating(em.createQuery(
                        "FROM Review r "
                                + "WHERE r.reservation.car.id = :carId AND r.madeByRider = true "
                                + "AND r.rating IS NOT NULL",
                        Review.class)
                .setParameter("carId", carId)
                .getResultList());
    }

    @Override
    public Optional<BigDecimal> findAverageRatingForCounterparty(final long counterpartyUserId, final boolean counterpartyIsOwner) {
        final String jpql = counterpartyIsOwner
                ? "FROM Review r "
                        + "WHERE r.madeByRider = true AND r.reservation.car.owner.id = :userId "
                        + "AND r.rating IS NOT NULL"
                : "FROM Review r "
                        + "WHERE r.madeByRider = false AND r.reservation.rider.id = :userId "
                        + "AND r.rating IS NOT NULL";
        return averageRating(em.createQuery(jpql, Review.class)
                .setParameter("userId", counterpartyUserId)
                .getResultList());
    }

    @Override
    public Map<Long, BigDecimal> findAverageRatingsAsOwnerForUserIds(final Collection<Long> userIds) {
        return findAverageRatingsForUserIds(userIds, true);
    }

    @Override
    public Map<Long, BigDecimal> findAverageRatingsAsRiderForUserIds(final Collection<Long> userIds) {
        return findAverageRatingsForUserIds(userIds, false);
    }

    private Map<Long, BigDecimal> findAverageRatingsForUserIds(
            final Collection<Long> userIds, final boolean counterpartyIsOwner) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        final String jpql = counterpartyIsOwner
                ? "FROM Review r "
                        + "JOIN FETCH r.reservation res "
                        + "JOIN FETCH res.car c "
                        + "JOIN FETCH c.owner "
                        + "WHERE r.madeByRider = true AND c.owner.id IN :userIds "
                        + "AND r.rating IS NOT NULL"
                : "FROM Review r "
                        + "JOIN FETCH r.reservation res "
                        + "JOIN FETCH res.rider "
                        + "WHERE r.madeByRider = false AND res.rider.id IN :userIds "
                        + "AND r.rating IS NOT NULL";
        final List<Review> reviews = em.createQuery(jpql, Review.class)
                .setParameter("userIds", userIds)
                .getResultList();
        final Map<Long, List<Review>> byUser = new HashMap<>();
        for (final Review review : reviews) {
            final long userId = counterpartyIsOwner
                    ? review.getReservation().getCar().getOwnerId()
                    : review.getReservation().getRiderId();
            byUser.computeIfAbsent(userId, ignored -> new ArrayList<>()).add(review);
        }
        final Map<Long, BigDecimal> averages = new HashMap<>();
        for (final Map.Entry<Long, List<Review>> entry : byUser.entrySet()) {
            averageRating(entry.getValue()).ifPresent(avg -> averages.put(entry.getKey(), avg));
        }
        return averages;
    }

    @Override
    public Page<Review> findReviewsReceivedByUser(
            final long userId, final ReservationParticipantRole recipientRole, final int page, final int pageSize) {
        // The rider's review is the one the owner receives, and the other way round.
        final List<Boolean> madeByRider = recipientRole == null
                ? List.of(true, false)
                : List.of(recipientRole == ReservationParticipantRole.OWNER);
        final long total = countReviewsReceivedByUser(userId, madeByRider);
        if (total == 0L) {
            return new Page<>(Collections.emptyList(), page, pageSize, 0L);
        }

        return loadPage(findReviewIdRowsReceivedByUser(userId, madeByRider, page, pageSize), page, pageSize, total);
    }

    private static Optional<BigDecimal> averageRating(final List<Review> reviews) {
        if (reviews.isEmpty()) {
            return Optional.empty();
        }
        BigDecimal sum = BigDecimal.ZERO;
        int count = 0;
        for (final Review review : reviews) {
            final Optional<Integer> rating = review.getRating();
            if (rating.isPresent()) {
                sum = sum.add(BigDecimal.valueOf(rating.get()));
                count++;
            }
        }
        if (count == 0) {
            return Optional.empty();
        }
        return Optional.of(sum.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP));
    }

    private long countReviewsReceivedByUser(final long userId, final List<Boolean> madeByRider) {
        final Long total = em.createQuery(
                        "SELECT COUNT(r) FROM Review r "
                                + "WHERE r.rating IS NOT NULL AND r.madeByRider IN (:madeByRider) AND ("
                                + "  (r.madeByRider = true AND r.reservation.car.owner.id = :userId)"
                                + "  OR (r.madeByRider = false AND r.reservation.rider.id = :userId)"
                                + ")",
                        Long.class)
                .setParameter("userId", userId)
                .setParameter("madeByRider", madeByRider)
                .getSingleResult();
        return total != null ? total : 0L;
    }

    private List<Number> findReviewIdRowsReceivedByUser(
            final long userId, final List<Boolean> madeByRider, final int page, final int pageSize) {
        return NativeRows.numbers(em.createNativeQuery(
                        "SELECT r.id "
                                + "FROM reviews r "
                                + "JOIN reservations res ON res.id = r.reservation_id "
                                + "JOIN cars c ON c.id = res.car_id "
                                + "WHERE r.rating IS NOT NULL AND r.made_by_rider IN (:madeByRider) AND ("
                                + "  (r.made_by_rider = TRUE AND c.owner_id = :userId)"
                                + "  OR (r.made_by_rider = FALSE AND res.rider_id = :userId)"
                                + ") "
                                + "ORDER BY r.created_at DESC, r.id DESC "
                                + "LIMIT :limit OFFSET :offset")
                .setParameter("userId", userId)
                .setParameter("madeByRider", madeByRider)
                .setParameter("limit", pageSize)
                .setParameter("offset", page * pageSize));
    }

    /**
     * The page of the reviews named by the rows of the native id query, each with its reservation, rider, car and
     * owner. A JPQL {@code WHERE r.id IN :ids} query does NOT preserve the {@code :ids} order, so the reviews are
     * reordered to keep the {@code created_at DESC, id DESC} order of the id query: without it, rows would appear
     * duplicated or missing across pages.
     */
    private Page<Review> loadPage(
            final List<Number> idRows, final int page, final int pageSize, final long total) {
        if (idRows.isEmpty()) {
            return new Page<>(Collections.emptyList(), page, pageSize, total);
        }
        final List<Long> ids = idRows.stream().map(Number::longValue).collect(Collectors.toList());
        final Map<Long, Review> byId = em.createQuery(
                        "FROM Review r "
                                + "JOIN FETCH r.reservation res "
                                + "JOIN FETCH res.rider rider "
                                + "JOIN FETCH res.car c "
                                + "JOIN FETCH c.owner owner "
                                + "WHERE r.id IN :ids",
                        Review.class)
                .setParameter("ids", ids)
                .getResultList()
                .stream()
                .collect(Collectors.toMap(Review::getId, Function.identity()));
        final List<Review> ordered = new ArrayList<>(ids.size());
        for (final Long id : ids) {
            final Review review = byId.get(id);
            if (review != null) {
                ordered.add(review);
            }
        }
        return new Page<>(ordered, page, pageSize, total);
    }
}
