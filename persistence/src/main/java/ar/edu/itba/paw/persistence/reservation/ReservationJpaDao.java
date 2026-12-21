package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javax.persistence.EntityManager;
import javax.persistence.LockModeType;
import javax.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarModel;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.models.dto.reservation.PaymentConfirmation;
import ar.edu.itba.paw.models.dto.reservation.ReceiptAttachment;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;
import ar.edu.itba.paw.persistence.car.CarPictureDao;
import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.bindParams;
import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.escapeLike;

@Transactional(readOnly = true)
@Repository
public class ReservationJpaDao implements ReservationDao {

    private static final String SELECT_BLOCKING_PROJECTION =
            "SELECT new " + BlockingReservationProjection.class.getName() + "(";

    private static final List<Reservation.Status> BLOCKING_STATUSES = Arrays.asList(
            Reservation.Status.PENDING, Reservation.Status.ACCEPTED, Reservation.Status.STARTED);

    /**
     * Cross-aggregate DAO intentionally injected to keep {@link #loadReservationCardsByIdNativeQuery}
     * down to three queries per page (id-pagination native SQL, JPQL {@code JOIN FETCH} for the
     * reservation + car catalog, and a batched cover-image lookup). Composing this at the service
     * layer would either reintroduce N+1 reads against {@code car_pictures} or force every
     * {@code ReservationCard} caller through a view-service shim. The same pattern lives in {@link ar.edu.itba.paw.persistence.car.CarJpaDao} and
     * {@link ar.edu.itba.paw.persistence.car.FavCarJpaDao}.
     */
    private final CarPictureDao carPictureDao;
    private final int paymentProofReminderLeadHours;
    private final Clock clock;

    @PersistenceContext
    private EntityManager em;

    @Autowired
    public ReservationJpaDao(
            final CarPictureDao carPictureDao,
            @Value("${app.reservation.payment-proof-reminder-lead-hours:2}") final int paymentProofReminderLeadHours,
            final Clock clock) {
        this.carPictureDao = carPictureDao;
        this.paymentProofReminderLeadHours = paymentProofReminderLeadHours;
        this.clock = clock;
    }

    /**
     * Locks the reservation row ({@code SELECT ... FOR UPDATE}) until the transaction ends and re-reads it.
     * {@code em.find(..., PESSIMISTIC_WRITE)} alone is not enough: when the reservation is already in the
     * persistence context (open-entity-manager-in-view, or loaded earlier by the service) Hibernate only locks
     * the row and keeps the old column values, so the checks below would run on stale state. Flushes first so
     * the refresh does not discard changes this transaction already made.
     */
    private Reservation findForUpdate(final long reservationId) {
        final Reservation reservation = em.find(Reservation.class, reservationId);
        if (reservation != null) {
            em.flush();
            em.refresh(reservation, LockModeType.PESSIMISTIC_WRITE);
        }
        return reservation;
    }

    @Override
    @Transactional
    public void lockReservation(final long reservationId) {
        findForUpdate(reservationId);
    }

    @Override
    public boolean hasActiveOverlapByCar(final long carId, final OffsetDateTime startDate, final OffsetDateTime endDate) {
        final Number count = (Number) em.createQuery(
                        "SELECT COUNT(r) FROM Reservation r "
                                + "WHERE r.car.id = :carId "
                                + "AND r.status IN :statuses "
                                + "AND r.startDate < :endDate "
                                + "AND r.endDate > :startDate")
                .setParameter("carId", carId)
                .setParameter("statuses", BLOCKING_STATUSES)
                .setParameter("endDate", endDate)
                .setParameter("startDate", startDate)
                .getSingleResult();
        return count != null && count.longValue() > 0;
    }

    @Override
    public boolean hasActiveOverlapByCarExcluding(
            final long carId,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final long excludingReservationId) {
        final Number count = (Number) em.createQuery(
                        "SELECT COUNT(r) FROM Reservation r "
                                + "WHERE r.car.id = :carId "
                                + "AND r.status IN :statuses "
                                + "AND r.id <> :excludeId "
                                + "AND r.startDate < :endDate "
                                + "AND r.endDate > :startDate")
                .setParameter("carId", carId)
                .setParameter("statuses", BLOCKING_STATUSES)
                .setParameter("excludeId", excludingReservationId)
                .setParameter("endDate", endDate)
                .setParameter("startDate", startDate)
                .getSingleResult();
        return count != null && count.longValue() > 0;
    }

    @Override
    public List<BlockingReservationProjection> findBlockingByCarId(final long carId) {
        return em.createQuery(
                        SELECT_BLOCKING_PROJECTION
                                + "r.id, r.car.id, r.startDate, r.endDate, r.status) "
                                + "FROM Reservation r WHERE r.car.id = :carId AND r.status IN :statuses "
                                + "ORDER BY r.startDate ASC",
                        BlockingReservationProjection.class)
                .setParameter("carId", carId)
                .setParameter("statuses", BLOCKING_STATUSES)
                .getResultList();
    }

    @Override
    public List<BlockingReservationProjection> findBlockingByCarIds(final Collection<Long> carIds) {
        if (carIds == null || carIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery(
                        SELECT_BLOCKING_PROJECTION
                                + "r.id, r.car.id, r.startDate, r.endDate, r.status) "
                                + "FROM Reservation r WHERE r.car.id IN :carIds AND r.status IN :statuses "
                                + "ORDER BY r.car.id ASC, r.startDate ASC",
                        BlockingReservationProjection.class)
                .setParameter("carIds", carIds)
                .setParameter("statuses", BLOCKING_STATUSES)
                .getResultList();
    }

    @Override
    public List<BlockingReservationProjection> findBlockingByCarIdExcluding(
            final long carId, final long excludingReservationId) {
        return em.createQuery(
                        SELECT_BLOCKING_PROJECTION
                                + "r.id, r.car.id, r.startDate, r.endDate, r.status) FROM Reservation r "
                                + "WHERE r.car.id = :carId AND r.status IN :statuses AND r.id <> :excludeId "
                                + "ORDER BY r.startDate ASC",
                        BlockingReservationProjection.class)
                .setParameter("carId", carId)
                .setParameter("statuses", BLOCKING_STATUSES)
                .setParameter("excludeId", excludingReservationId)
                .getResultList();
    }

    @Override
    public List<BlockingReservationProjection> findBlockingByCarIdInRange(
            final long carId, final OffsetDateTime from, final OffsetDateTime to) {
        return em.createQuery(
                        SELECT_BLOCKING_PROJECTION
                                + "r.id, r.car.id, r.startDate, r.endDate, r.status) "
                                + "FROM Reservation r WHERE r.car.id = :carId AND r.status IN :statuses "
                                + "AND r.startDate < :to AND r.endDate > :from ORDER BY r.startDate ASC",
                        BlockingReservationProjection.class)
                .setParameter("carId", carId)
                .setParameter("statuses", BLOCKING_STATUSES)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
    }

    @Override
    @Transactional
    public Reservation createReservationForCar(
            final long riderId,
            final long carId,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final Reservation.Status status,
            final BigDecimal totalPrice,
            final OffsetDateTime paymentProofDeadlineAt) {
        final User riderRef = em.getReference(User.class, riderId);
        final Car carRef = em.getReference(Car.class, carId);
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final Reservation reservation = Reservation.builder()
                .rider(riderRef)
                .car(carRef)
                .startDate(startDate)
                .endDate(endDate)
                .status(status)
                .totalPrice(totalPrice)
                .createdAt(now)
                .updatedAt(now)
                .paymentProofDeadlineAt(paymentProofDeadlineAt)
                .carReturned(false)
                .paymentRefundRequired(false)
                .returnReminderEmailSent(false)
                .returnCheckoutEmailSent(false)
                .riderReviewInviteEmailSent(false)
                .pendingPaymentProofEmailSent(false)
                .pendingRefundEmailSent(false)
                .pickupReminderEmailSent(false)
                .build();
        em.persist(reservation);
        return reservation;
    }

    @Override
    @Transactional
    public int cancelPendingMissingPaymentProofIfEligible(final long reservationId, final OffsetDateTime now) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null || r.getStatus() != Reservation.Status.PENDING) {
            return 0;
        }
        if (r.getPaymentProofDeadlineAt().map(deadline -> !now.isAfter(deadline)).orElse(true)) {
            return 0;
        }
        if (r.getPaymentReceiptFileId().isPresent()) {
            return 0;
        }
        r.setStatus(Reservation.Status.CANCELLED_DUE_TO_MISSING_PAYMENT_PROOF);
        r.setUpdatedAt(now);
        return 1;
    }

    @Override
    @Transactional
    public int acceptPendingWithPaymentReceiptPastDeadline(final long reservationId, final OffsetDateTime now) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null || r.getStatus() != Reservation.Status.PENDING) {
            return 0;
        }
        if (r.getPaymentProofDeadlineAt().map(deadline -> !now.isAfter(deadline)).orElse(true)) {
            return 0;
        }
        if (r.getPaymentReceiptFileId().isEmpty()) {
            return 0;
        }
        r.setStatus(Reservation.Status.ACCEPTED);
        r.setUpdatedAt(now);
        return 1;
    }

    @Override
    @Transactional
    public ReceiptAttachment attachPaymentReceipt(
            final long reservationId, final long riderId, final long storedFileId, final OffsetDateTime now) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null || r.getRiderId() != riderId || r.getStatus() != Reservation.Status.PENDING) {
            return ReceiptAttachment.rejected();
        }
        if (r.getPaymentProofDeadlineAt().map(now::isAfter).orElse(false)) {
            return ReceiptAttachment.rejected();
        }
        final Optional<Long> previous = r.getPaymentReceiptFileId();
        r.setPaymentReceiptFile(em.getReference(StoredFile.class, storedFileId));
        r.setUpdatedAt(now);
        return previous.map(ReceiptAttachment::replacing).orElseGet(ReceiptAttachment::created);
    }

    @Override
    @Transactional
    public PaymentConfirmation acceptWithPaymentReceipt(
            final long reservationId, final long riderId, final OffsetDateTime now) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null || r.getRiderId() != riderId) {
            return PaymentConfirmation.NOT_FOUND;
        }
        if (r.getStatus() != Reservation.Status.PENDING) {
            return PaymentConfirmation.NOT_PENDING;
        }
        if (r.getPaymentProofDeadlineAt().map(now::isAfter).orElse(false)) {
            return PaymentConfirmation.DEADLINE_PASSED;
        }
        if (r.getPaymentReceiptFileId().isEmpty()) {
            return PaymentConfirmation.RECEIPT_MISSING;
        }
        r.setStatus(Reservation.Status.ACCEPTED);
        r.setUpdatedAt(now);
        return PaymentConfirmation.ACCEPTED;
    }

    @Override
    public Optional<Reservation> getReservationById(final long id) {
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE r.id = :id",
                        Reservation.class)
                .setParameter("id", id)
                .getResultList().stream().findAny();
    }

    @Override
    public Optional<Reservation> getOwnerReservationById(final long ownerId, final long reservationId) {
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE r.id = :reservationId AND c.owner.id = :ownerId",
                        Reservation.class)
                .setParameter("reservationId", reservationId)
                .setParameter("ownerId", ownerId)
                .getResultList().stream().findAny();
    }

    @Override
    public boolean existsByRiderIdAndCarId(final long riderId, final long carId) {
        final Number count = (Number) em.createQuery(
                        "SELECT COUNT(r) FROM Reservation r "
                                + "WHERE r.rider.id = :riderId AND r.car.id = :carId")
                .setParameter("riderId", riderId)
                .setParameter("carId", carId)
                .getSingleResult();
        return count != null && count.longValue() > 0;
    }

    @Override
    public boolean existsBetweenUsers(final long userId, final long otherUserId) {
        final Number count = (Number) em.createQuery(
                        "SELECT COUNT(r) FROM Reservation r "
                                + "WHERE ((r.rider.id = :userId AND r.car.owner.id = :otherUserId) "
                                + "OR (r.rider.id = :otherUserId AND r.car.owner.id = :userId)) "
                                + "AND r.status IN :statuses")
                .setParameter("userId", userId)
                .setParameter("otherUserId", otherUserId)
                .setParameter("statuses", EnumSet.of(
                        Reservation.Status.PENDING, Reservation.Status.ACCEPTED,
                        Reservation.Status.STARTED, Reservation.Status.FINISHED))
                .getSingleResult();
        return count != null && count.longValue() > 0;
    }

    @Override
    public Page<ReservationCard> getRiderReservationCards(final ReservationSearchCriteria criteria) {
        final int page = criteria.getPage();
        final int pageSize = criteria.getPageSize();
        final Map<String, Object> countParams = new HashMap<>();
        countParams.put("riderId", criteria.getRiderId());
        final StringBuilder countSql = new StringBuilder(
                "SELECT COUNT(*) FROM reservations r "
                        + "JOIN cars c ON c.id = r.car_id "
                        + "WHERE r.rider_id = :riderId ");
        appendReservationFilters(countSql, countParams, criteria);
        final Number total = (Number) bindParams(em.createNativeQuery(countSql.toString()), countParams).getSingleResult();

        final int offset = page * pageSize;
        final Map<String, Object> listParams = new HashMap<>();
        listParams.put("riderId", criteria.getRiderId());
        listParams.put("limit", pageSize);
        listParams.put("offset", offset);
        final StringBuilder idSql = new StringBuilder(
                "SELECT r.id FROM reservations r "
                + "JOIN cars c ON c.id = r.car_id "
                + "WHERE r.rider_id = :riderId ");
        appendReservationFilters(idSql, listParams, criteria);
        idSql.append("ORDER BY ").append(buildReservationOrderBy(criteria.getSortBy(), criteria.getSortDirection()))
             .append(" LIMIT :limit OFFSET :offset");
        final List<ReservationCard> content = loadReservationCardsByIdNativeQuery(idSql.toString(), listParams);
        return new Page<>(content, page, pageSize, total != null ? total.longValue() : 0L);
    }

    @Override
    public List<Long> findAcceptedReservationIdsWithStartOnOrBefore(final OffsetDateTime now) {
        return em.createQuery(
                        "SELECT r.id FROM Reservation r "
                                + "WHERE r.status = :status AND r.startDate <= :now "
                                + "ORDER BY r.startDate ASC, r.id ASC",
                        Long.class)
                .setParameter("status", Reservation.Status.ACCEPTED)
                .setParameter("now", now)
                .getResultList();
    }

    @Override
    @Transactional
    public int transitionAcceptedToStartedIfDue(final long reservationId, final OffsetDateTime now) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null
                || r.getStatus() != Reservation.Status.ACCEPTED
                || r.getStartDate().isAfter(now)) {
            return 0;
        }
        r.setStatus(Reservation.Status.STARTED);
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    public List<Long> findStartedReservationIdsWithEndOnOrBefore(final OffsetDateTime cutoff) {
        return em.createQuery(
                        "SELECT r.id FROM Reservation r "
                                + "WHERE r.status = :status AND r.endDate <= :cutoff "
                                + "ORDER BY r.endDate ASC, r.id ASC",
                        Long.class)
                .setParameter("status", Reservation.Status.STARTED)
                .setParameter("cutoff", cutoff)
                .getResultList();
    }

    @Override
    @Transactional
    public int finishStartedIfOverdue(
            final long reservationId, final OffsetDateTime cutoff, final OffsetDateTime now) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null || r.getStatus() != Reservation.Status.STARTED || r.getEndDate().isAfter(cutoff)) {
            return 0;
        }
        r.setStatus(Reservation.Status.FINISHED);
        r.setUpdatedAt(now);
        return 1;
    }

    @Override
    public Page<ReservationCard> getOwnerReservationCards(final ReservationSearchCriteria criteria) {
        final int page = criteria.getPage();
        final int pageSize = criteria.getPageSize();
        final Map<String, Object> countParams = new HashMap<>();
        countParams.put("ownerId", criteria.getOwnerId());
        final StringBuilder countSql = new StringBuilder(
                "SELECT COUNT(*) FROM reservations r "
                        + "JOIN cars c ON c.id = r.car_id "
                        + "WHERE c.owner_id = :ownerId ");
        appendReservationFilters(countSql, countParams, criteria);
        final Number total = (Number) bindParams(em.createNativeQuery(countSql.toString()), countParams).getSingleResult();

        final int offset = page * pageSize;
        final Map<String, Object> listParams = new HashMap<>();
        listParams.put("ownerId", criteria.getOwnerId());
        listParams.put("limit", pageSize);
        listParams.put("offset", offset);
        final StringBuilder idSql = new StringBuilder(
                "SELECT r.id FROM reservations r "
                + "JOIN cars c ON c.id = r.car_id "
                + "WHERE c.owner_id = :ownerId ");
        appendReservationFilters(idSql, listParams, criteria);
        idSql.append("ORDER BY ").append(buildReservationOrderBy(criteria.getSortBy(), criteria.getSortDirection()))
             .append(" LIMIT :limit OFFSET :offset");
        final List<ReservationCard> content = loadReservationCardsByIdNativeQuery(idSql.toString(), listParams);
        return new Page<>(content, page, pageSize, total != null ? total.longValue() : 0L);
    }

    @Override
    @Transactional
    public int updateReservationStatus(final long reservationId, final String status) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null) {
            return 0;
        }
        r.setStatus(Reservation.Status.valueOf(status.toUpperCase(Locale.ROOT)));
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    @Transactional
    public int updateRiderPendingReservationPeriod(
            final long reservationId,
            final long riderId,
            final OffsetDateTime newStartDate,
            final OffsetDateTime newEndDate,
            final BigDecimal newTotalPrice) {
        // Pessimistic write lock so a concurrent overlap check / payment-proof upload cannot race with
        // the period mutation: the row must stay in PENDING + no-receipt while we re-validate and write.
        final Reservation r = findForUpdate(reservationId);
        final OffsetDateTime now = OffsetDateTime.now(clock);
        if (r == null
                || r.getRiderId() != riderId
                || r.getStatus() != Reservation.Status.PENDING
                || r.getPaymentReceiptFileId().isPresent()
                || r.getPaymentProofDeadlineAt().map(now::isAfter).orElse(false)) {
            return 0;
        }
        // The payment-proof deadline (and its reminder flag) stay as they were: editing the period must not
        // extend the time the car is held without payment.
        r.setStartDate(newStartDate);
        r.setEndDate(newEndDate);
        r.setTotalPrice(newTotalPrice);
        r.setUpdatedAt(now);
        return 1;
    }

    @Override
    public Page<ReservationCard> getCarReservationCards(
            final long ownerId,
            final long carId,
            final int page,
            final int pageSize,
            final String statusFilter) {
        final Map<String, Object> countParams = new HashMap<>();
        countParams.put("ownerId", ownerId);
        countParams.put("carId", carId);
        final StringBuilder countSql = new StringBuilder(
                "SELECT COUNT(*) FROM reservations r "
                        + "JOIN cars c ON c.id = r.car_id "
                        + "WHERE c.owner_id = :ownerId AND r.car_id = :carId ");
        if (statusFilter != null) {
            countSql.append("AND LOWER(r.status) = :statusFilter ");
            countParams.put("statusFilter", statusFilter);
        }
        final Number total = (Number) bindParams(em.createNativeQuery(countSql.toString()), countParams).getSingleResult();

        final int offset = page * pageSize;
        final Map<String, Object> listParams = new HashMap<>();
        listParams.put("ownerId", ownerId);
        listParams.put("carId", carId);
        listParams.put("limit", pageSize);
        listParams.put("offset", offset);
        final StringBuilder idSql = new StringBuilder(
                "SELECT r.id FROM reservations r "
                + "JOIN cars c ON c.id = r.car_id "
                + "WHERE c.owner_id = :ownerId AND r.car_id = :carId ");
        if (statusFilter != null) {
            idSql.append("AND LOWER(r.status) = :statusFilter ");
            listParams.put("statusFilter", statusFilter);
        }
        idSql.append("ORDER BY r.created_at DESC, r.id DESC LIMIT :limit OFFSET :offset");
        final List<ReservationCard> content = loadReservationCardsByIdNativeQuery(idSql.toString(), listParams);
        return new Page<>(content, page, pageSize, total != null ? total.longValue() : 0L);
    }

    @Override
    @Transactional
    public int markCarReturned(final long reservationId, final long ownerUserId) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null || r.getCar().getOwner().getId() != ownerUserId) {
            return 0;
        }
        if (r.isCarReturned()) {
            return 1;
        }
        final Reservation.Status status = r.getStatus();
        if (status != Reservation.Status.ACCEPTED
                && status != Reservation.Status.STARTED
                && status != Reservation.Status.FINISHED) {
            return 0;
        }
        final OffsetDateTime now = OffsetDateTime.now(clock);
        if (!now.isAfter(r.getEndDate())) {
            return 0;
        }
        r.setCarReturned(true);
        r.setCarReturnedAt(now);
        r.setUpdatedAt(now);
        return 1;
    }

    @Override
    @Transactional
    public int claimReturnReminderEmailSent(final long reservationId) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null
                || r.isReturnReminderEmailSent()
                || !ReservationQueries.RETURN_EMAIL_ACTIVE_STATUSES.contains(r.getStatus())) {
            return 0;
        }
        r.setReturnReminderEmailSent(true);
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    @Transactional
    public int claimPickupReminderEmailSent(final long reservationId) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null
                || r.isPickupReminderEmailSent()
                || r.getStatus() != Reservation.Status.ACCEPTED) {
            return 0;
        }
        r.setPickupReminderEmailSent(true);
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    @Transactional
    public int claimReturnCheckoutEmailSent(final long reservationId) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null
                || r.isReturnCheckoutEmailSent()
                || r.isCarReturned()
                || !ReservationQueries.RETURN_EMAIL_ACTIVE_STATUSES.contains(r.getStatus())) {
            return 0;
        }
        r.setReturnCheckoutEmailSent(true);
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    @Transactional
    public int claimRiderReviewInviteEmailSent(final long reservationId) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null
                || r.isRiderReviewInviteEmailSent()
                || !ReservationQueries.RIDER_REVIEW_INVITE_STATUSES.contains(r.getStatus())
                || hasRiderReview(reservationId)) {
            return 0;
        }
        r.setRiderReviewInviteEmailSent(true);
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    private boolean hasRiderReview(final long reservationId) {
        return em.createQuery(
                        "SELECT COUNT(rv) FROM Review rv "
                                + "WHERE rv.reservation.id = :reservationId AND rv.madeByRider = TRUE",
                        Long.class)
                .setParameter("reservationId", reservationId)
                .getSingleResult() > 0L;
    }

    @Override
    @Transactional
    public int claimPendingPaymentProofEmailSent(final long reservationId) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null
                || r.isPendingPaymentproofEmailSent()
                || r.getStatus() != Reservation.Status.PENDING
                || r.getPaymentReceiptFileId().isPresent()) {
            return 0;
        }
        r.setPendingPaymentproofEmailSent(true);
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    @Transactional
    public int updateParticipantCancellationWithRefundMeta(
            final long reservationId,
            final String statusLower,
            final OffsetDateTime refundProofDeadlineIfPaid) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null) {
            return 0;
        }
        final Reservation.Status target = Reservation.Status.valueOf(statusLower.toUpperCase(Locale.ROOT));
        if (target != Reservation.Status.CANCELLED_BY_RIDER && target != Reservation.Status.CANCELLED_BY_OWNER) {
            return 0;
        }
        final Reservation.Status current = r.getStatus();
        if (current == Reservation.Status.PENDING) {
            // A PENDING row with a receipt is being accepted: not cancellable through this path.
            if (r.getPaymentReceiptFileId().isPresent()) {
                return 0;
            }
        } else if (current == Reservation.Status.ACCEPTED) {
            final OffsetDateTime now = OffsetDateTime.now(clock);
            if (!now.isBefore(r.getStartDate())) {
                return 0;
            }
        } else {
            return 0;
        }
        // Decided on the locked, re-read row: the rider paid iff a receipt is attached. The caller's copy may
        // predate a payment that was accepted in the meantime.
        final boolean refundRequired = r.getPaymentReceiptFileId().isPresent();
        r.setStatus(target);
        r.setPaymentRefundRequired(refundRequired);
        r.setRefundProofDeadlineAt(refundRequired ? refundProofDeadlineIfPaid : null);
        r.setPaymentRefundReceiptFile(null);
        r.setPendingRefundEmailSent(false);
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    @Transactional
    public int applyAdminCarPauseCancellation(
            final long reservationId, final OffsetDateTime refundProofDeadlineIfPaid) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null) {
            return 0;
        }
        switch (r.getStatus()) {
            case PENDING -> {
                if (r.getPaymentReceiptFileId().isPresent()) {
                    return applyConfirmedAdminPauseCancellation(r, refundProofDeadlineIfPaid);
                }
                r.setStatus(Reservation.Status.CANCELLED_BY_OWNER);
                r.setPaymentRefundRequired(false);
                r.setRefundProofDeadlineAt(null);
                r.setPaymentRefundReceiptFile(null);
                r.setPendingRefundEmailSent(false);
            }
            case ACCEPTED -> {
                final int updated = applyConfirmedAdminPauseCancellation(r, refundProofDeadlineIfPaid);
                if (updated == 0) {
                    return 0;
                }
            }
            default -> {
                return 0;
            }
        }
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    public List<Reservation> findReservationsCancelledByAdminPause(final long carId) {
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE c.id = :carId AND r.status IN :statuses "
                                + "ORDER BY r.id ASC",
                        Reservation.class)
                .setParameter("carId", carId)
                .setParameter("statuses", List.of(Reservation.Status.PENDING, Reservation.Status.ACCEPTED))
                .getResultList();
    }

    private static int applyConfirmedAdminPauseCancellation(
            final Reservation r, final OffsetDateTime refundProofDeadlineIfPaid) {
        // Decided on the locked, re-read row: the rider paid iff a receipt is attached.
        final boolean refundRequired = r.getPaymentReceiptFileId().isPresent();
        r.setStatus(Reservation.Status.CANCELLED_BY_OWNER);
        r.setPaymentRefundRequired(refundRequired);
        r.setRefundProofDeadlineAt(refundRequired ? refundProofDeadlineIfPaid : null);
        r.setPaymentRefundReceiptFile(null);
        r.setPendingRefundEmailSent(false);
        return 1;
    }

    @Override
    @Transactional
    public ReceiptAttachment attachRefundReceipt(
            final long reservationId, final long ownerUserId, final long storedFileId, final OffsetDateTime now) {
        // Ownership uses getOwnerId() on the car proxy, so no JOIN FETCH widens the FOR UPDATE.
        final Reservation r = findForUpdate(reservationId);
        if (r == null || r.getCar().getOwnerId() != ownerUserId || !r.isPaymentRefundRequired()) {
            return ReceiptAttachment.rejected();
        }
        final Reservation.Status s = r.getStatus();
        if (s != Reservation.Status.CANCELLED_BY_OWNER && s != Reservation.Status.CANCELLED_BY_RIDER) {
            return ReceiptAttachment.rejected();
        }
        final Optional<Long> previous = r.getPaymentRefundReceiptFileId();
        r.setPaymentRefundReceiptFile(em.getReference(StoredFile.class, storedFileId));
        r.setPendingRefundEmailSent(true);
        r.setUpdatedAt(now);
        return previous.map(ReceiptAttachment::replacing).orElseGet(ReceiptAttachment::created);
    }

    @Override
    @Transactional
    public int claimPendingRefundEmailSent(final long reservationId) {
        final Reservation r = findForUpdate(reservationId);
        if (r == null
                || r.isPendingRefundEmailSent()
                || !r.isPaymentRefundRequired()
                || r.getPaymentRefundReceiptFileId().isPresent()
                || !ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES.contains(r.getStatus())) {
            return 0;
        }
        r.setPendingRefundEmailSent(true);
        r.setUpdatedAt(OffsetDateTime.now(clock));
        return 1;
    }

    @Override
    public boolean hasActiveReservationsOrPendingRefunds(final long userId) {
        final Number count = (Number) em.createQuery(
                        "SELECT COUNT(r) FROM Reservation r "
                                + "WHERE (r.rider.id = :userId OR r.car.owner.id = :userId) "
                                + "AND (r.status IN :blockingStatuses "
                                + "OR (r.status IN :cancelledStatuses "
                                + "AND r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL))")
                .setParameter("userId", userId)
                .setParameter("blockingStatuses", BLOCKING_STATUSES)
                .setParameter("cancelledStatuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getSingleResult();
        return count != null && count.longValue() > 0L;
    }

    @Override
    public Page<ReservationCard> findAllReservationCards(final ReservationSearchCriteria criteria) {
        final int page = criteria.getPage();
        final int pageSize = criteria.getPageSize();
        final Map<String, Object> countParams = new HashMap<>();
        final StringBuilder countSql = new StringBuilder(
                "SELECT COUNT(*) FROM reservations r "
                        + "JOIN cars c ON c.id = r.car_id "
                        + "WHERE 1=1 ");
        appendReservationFilters(countSql, countParams, criteria);
        final Number total = (Number) bindParams(em.createNativeQuery(countSql.toString()), countParams).getSingleResult();

        final int offset = page * pageSize;
        final Map<String, Object> listParams = new HashMap<>();
        listParams.put("limit", pageSize);
        listParams.put("offset", offset);
        final StringBuilder idSql = new StringBuilder(
                "SELECT r.id FROM reservations r "
                        + "JOIN cars c ON c.id = r.car_id "
                        + "WHERE 1=1 ");
        appendReservationFilters(idSql, listParams, criteria);
        idSql.append("ORDER BY ").append(buildReservationOrderBy(criteria.getSortBy(), criteria.getSortDirection()))
                .append(" LIMIT :limit OFFSET :offset");
        final List<ReservationCard> content = loadReservationCardsByIdNativeQuery(idSql.toString(), listParams);
        return new Page<>(content, page, pageSize, total != null ? total.longValue() : 0L);
    }

    // ---- SQL helpers ----

    private static void appendReservationFilters(
            final StringBuilder sql,
            final Map<String, Object> params,
            final ReservationSearchCriteria criteria) {
        if (criteria.getCarId() != null) {
            sql.append("AND r.car_id = :carId ");
            params.put("carId", criteria.getCarId());
        }
        if (!criteria.getStatusFilters().isEmpty()) {
            sql.append("AND LOWER(r.status) IN (:resStatuses) ");
            params.put("resStatuses", criteria.getStatusFilters());
        }
        final String textQuery = criteria.getTextQuery();
        if (textQuery != null) {
            final String q = "%" + escapeLike(textQuery) + "%";
            sql.append("AND EXISTS (SELECT 1 FROM car_models cm "
                    + "JOIN car_brands cb ON cb.id = cm.brand_id "
                    + "WHERE cm.id = c.model_id "
                    + "AND (LOWER(cb.name) LIKE LOWER(:resSearch) ESCAPE '\\' "
                    + "OR LOWER(cm.name) LIKE LOWER(:resSearch) ESCAPE '\\')) ");
            params.put("resSearch", q);
        }
        if (!criteria.getCarTypes().isEmpty()) {
            sql.append("AND EXISTS (SELECT 1 FROM car_models cm "
                    + "WHERE cm.id = c.model_id AND cm.type IN (:resCarTypes)) ");
            params.put("resCarTypes", criteria.getCarTypes());
        }
        if (!criteria.getTransmissions().isEmpty()) {
            sql.append("AND c.transmission IN (:resTransmissions) ");
            params.put("resTransmissions", criteria.getTransmissions());
        }
        if (!criteria.getPowertrains().isEmpty()) {
            sql.append("AND c.powertrain IN (:resPowertrains) ");
            params.put("resPowertrains", criteria.getPowertrains());
        }
        if (criteria.getMinPrice() != null) {
            sql.append("AND r.total_price >= :resMinPrice ");
            params.put("resMinPrice", criteria.getMinPrice());
        }
        if (criteria.getMaxPrice() != null) {
            sql.append("AND r.total_price <= :resMaxPrice ");
            params.put("resMaxPrice", criteria.getMaxPrice());
        }
        final List<String> ratingBands = criteria.getRatingBands();
        if (!ratingBands.isEmpty()) {
            final List<String> conditions = new ArrayList<>();
            if (ratingBands.contains("UNDER_2")) {
                conditions.add("c.rating_avg < 2");
            }
            if (ratingBands.contains("2_TO_3")) {
                conditions.add("(c.rating_avg >= 2 AND c.rating_avg < 3)");
            }
            if (ratingBands.contains("3_TO_4")) {
                conditions.add("(c.rating_avg >= 3 AND c.rating_avg < 4)");
            }
            if (ratingBands.contains("OVER_4")) {
                conditions.add("c.rating_avg >= 4");
            }
            if (!conditions.isEmpty()) {
                sql.append("AND (").append(String.join(" OR ", conditions)).append(") ");
            }
        }
    }

    private static String buildReservationOrderBy(final String sortBy, final String sortDirection) {
        final String dir = "asc".equalsIgnoreCase(sortDirection) ? "ASC" : "DESC";
        if ("price".equals(sortBy)) {
            return "r.total_price " + dir + ", r.id DESC";
        } else if ("rating".equals(sortBy)) {
            return "c.rating_avg " + dir + " NULLS LAST, r.id DESC";
        } else {
            return "r.created_at " + dir + ", r.id DESC";
        }
    }

    /**
     * Real "1+1" pattern: a NATIVE query selects just the reservation IDs (the only place where
     * pagination forces native SQL because we need to keep dialect-specific {@code LIMIT/OFFSET}
     * and the filter SQL), and then JPQL with {@code JOIN FETCH} hydrates each {@link Reservation}
     * along with its catalog associations. The cover image is asked to {@link CarPictureDao} so
     * this DAO does not touch the {@code car_pictures} table itself.
     */
    private List<ReservationCard> loadReservationCardsByIdNativeQuery(
            final String idSql, final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        final List<Number> rawIds = bindParams(em.createNativeQuery(idSql), params).getResultList();
        if (rawIds.isEmpty()) {
            return List.of();
        }
        final List<Long> orderedIds = new ArrayList<>(rawIds.size());
        for (final Number n : rawIds) {
            orderedIds.add(n.longValue());
        }
        final List<Reservation> reservations = em.createQuery(
                        "FROM Reservation r "
                                + "JOIN FETCH r.car c "
                                + "LEFT JOIN FETCH c.carModel cm "
                                + "LEFT JOIN FETCH cm.brand "
                                + "WHERE r.id IN :ids",
                        Reservation.class)
                .setParameter("ids", orderedIds)
                .getResultList();
        final Map<Long, Reservation> byId = new HashMap<>(reservations.size());
        final LinkedHashSet<Long> carIds = new LinkedHashSet<>(reservations.size());
        for (final Reservation r : reservations) {
            byId.put(r.getId(), r);
            carIds.add(r.getCar().getId());
        }
        final Map<Long, Long> coverByCar = carPictureDao.findCoverPictureIdsByCarIds(carIds);
        final List<ReservationCard> cards = new ArrayList<>(orderedIds.size());
        for (final Long id : orderedIds) {
            final Reservation r = byId.get(id);
            if (r == null) {
                continue;
            }
            final Car c = r.getCar();
            final CarModel model = c.getCarModel().orElse(null);
            final String brandName = model == null || model.getBrand() == null ? null : model.getBrand().getName();
            final String modelName = model == null ? null : model.getName();
            final long imageId = coverByCar.getOrDefault(c.getId(), 0L);
            cards.add(new ReservationCard(
                    r.getId(), c.getId(), brandName, modelName,
                    r.getTotalPrice(), imageId,
                    r.getStartDate(), r.getEndDate(), r.getStatus()));
        }
        return cards;
    }

    @Override
    public Optional<ReservationCard> findReservationCardById(final long reservationId) {
        final List<ReservationCard> cards = loadReservationCardsByIdNativeQuery(
                "SELECT r.id FROM reservations r WHERE r.id = :reservationId",
                Map.of("reservationId", reservationId));
        return cards.isEmpty() ? Optional.empty() : Optional.of(cards.get(0));
    }
}
