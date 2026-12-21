package ar.edu.itba.paw.persistence.reservation;

import java.time.OffsetDateTime;
import java.util.List;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

@Transactional(readOnly = true)
@Repository
public class ReservationNotificationJpaDao implements ReservationNotificationDao {

    private final int paymentProofReminderLeadHours;

    @PersistenceContext
    private EntityManager em;

    @Autowired
    public ReservationNotificationJpaDao(
            @Value("${app.reservation.payment-proof-reminder-lead-hours:2}") final int paymentProofReminderLeadHours) {
        this.paymentProofReminderLeadHours = paymentProofReminderLeadHours;
    }

    @Override
    public List<Reservation> getReminderReservations(final OffsetDateTime from, final OffsetDateTime to) {
        // ReservationReminderScheduler iterates this list outside any transaction (the @Transactional
        // boundary on findReminderReservations closes when the query returns) and reads
        // reservation.getCar(), car.getOwner(), car.getBrand()/getModel() and reservation.getRider().
        // Without JOIN FETCH those LAZY associations would trip LazyInitializationException once the
        // session is closed; mirror the patterns used by getOwner/getRiderReservationById further down.
        return em.createQuery(
                        "FROM Reservation r "
                                + "JOIN FETCH r.rider rider "
                                + "JOIN FETCH r.car c "
                                + "JOIN FETCH c.owner owner "
                                + "LEFT JOIN FETCH c.carModel cm "
                                + "LEFT JOIN FETCH cm.brand "
                                + "WHERE r.status = :status AND r.startDate >= :from AND r.startDate < :to "
                                + "AND r.pickupReminderEmailSent = FALSE",
                        Reservation.class)
                .setParameter("status", Reservation.Status.ACCEPTED)
                .setParameter("from", from)
                .setParameter("to", to)
                .getResultList();
    }

    @Override
    public List<Reservation> findPendingPaymentPastDeadline(final OffsetDateTime now) {
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE r.status = :status "
                                + "AND r.paymentProofDeadlineAt IS NOT NULL AND r.paymentProofDeadlineAt < :now "
                                + "ORDER BY r.id ASC",
                        Reservation.class)
                .setParameter("status", Reservation.Status.PENDING)
                .setParameter("now", now)
                .getResultList();
    }

    @Override
    public List<Reservation> findReservationsForReturnReminderEmail(final OffsetDateTime now, final int hoursBeforeCheckout) {
        final OffsetDateTime windowEnd = now.plusHours(hoursBeforeCheckout);
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE r.status IN :statuses "
                                + "AND r.returnReminderEmailSent = FALSE "
                                + "AND r.endDate > :now "
                                + "AND r.endDate <= :windowEnd",
                        Reservation.class)
                .setParameter("statuses", ReservationQueries.RETURN_EMAIL_ACTIVE_STATUSES)
                .setParameter("now", now)
                .setParameter("windowEnd", windowEnd)
                .getResultList();
    }

    @Override
    public List<Reservation> findReservationsForReturnCheckoutEmail(final OffsetDateTime now) {
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE r.status IN :statuses "
                                + "AND r.returnCheckoutEmailSent = FALSE "
                                + "AND r.carReturned = FALSE "
                                + "AND r.endDate <= :now",
                        Reservation.class)
                .setParameter("statuses", ReservationQueries.RETURN_EMAIL_ACTIVE_STATUSES)
                .setParameter("now", now)
                .getResultList();
    }

    @Override
    public List<Reservation> findReservationsForRiderReviewInviteEmail(final OffsetDateTime now) {
        // NOT EXISTS sub-query navigates the Review entity (no native join to the reviews table).
        // JOIN FETCH rider + car + carModel + brand so callers that read resolveRider() and
        // resolveVehicleLabelFromReservation() (which touch rider, car.getBrand() and
        // car.getModel()) do not trigger per-row SELECTs on users, cars, car_models and
        // car_brands. LEFT JOIN FETCH on the catalog side keeps the query safe for any
        // pre-backfill cars that still have model_id = NULL.
        return em.createQuery(
                        "FROM Reservation r "
                                + "JOIN FETCH r.rider "
                                + "JOIN FETCH r.car c "
                                + "LEFT JOIN FETCH c.carModel cm "
                                + "LEFT JOIN FETCH cm.brand "
                                + "WHERE r.status IN :statuses "
                                + "AND r.riderReviewInviteEmailSent = FALSE "
                                + "AND r.endDate < :now "
                                + "AND NOT EXISTS ("
                                + "  SELECT 1 FROM Review rv "
                                + "  WHERE rv.reservation = r AND rv.madeByRider = TRUE)",
                        Reservation.class)
                .setParameter("statuses", ReservationQueries.RIDER_REVIEW_INVITE_STATUSES)
                .setParameter("now", now)
                .getResultList();
    }

    @Override
    public List<Reservation> findReservationsForRiderReviewAutoSkip(
            final OffsetDateTime now, final OffsetDateTime endDateCutoff) {
        return em.createQuery(
                        "FROM Reservation r "
                                + "WHERE r.status IN :statuses "
                                + "AND r.endDate <= :endDateCutoff "
                                + "AND NOT EXISTS ("
                                + "  SELECT 1 FROM Review rv "
                                + "  WHERE rv.reservation = r AND rv.madeByRider = TRUE)",
                        Reservation.class)
                .setParameter("statuses", ReservationQueries.REVIEW_AUTO_SKIP_STATUSES)
                .setParameter("endDateCutoff", endDateCutoff)
                .getResultList();
    }

    @Override
    public List<Reservation> findReservationsForOwnerReviewAutoSkip(
            final OffsetDateTime now, final OffsetDateTime carReturnedAtCutoff) {
        return em.createQuery(
                        "FROM Reservation r "
                                + "JOIN FETCH r.car c "
                                + "JOIN FETCH c.owner "
                                + "WHERE r.status IN :statuses "
                                + "AND r.carReturned = TRUE "
                                + "AND r.carReturnedAt IS NOT NULL "
                                + "AND r.carReturnedAt <= :carReturnedAtCutoff "
                                + "AND NOT EXISTS ("
                                + "  SELECT 1 FROM Review rv "
                                + "  WHERE rv.reservation = r AND rv.madeByRider = FALSE)",
                        Reservation.class)
                .setParameter("statuses", ReservationQueries.REVIEW_AUTO_SKIP_STATUSES)
                .setParameter("carReturnedAtCutoff", carReturnedAtCutoff)
                .getResultList();
    }

    @Override
    public List<Reservation> findReservationsWithDuePendingPaymentProof(final OffsetDateTime now) {
        final int leadHours = Math.max(1, paymentProofReminderLeadHours);
        final OffsetDateTime windowEnd = now.plusHours(leadHours);
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE r.status = :status "
                                + "AND r.paymentProofDeadlineAt IS NOT NULL "
                                + "AND r.paymentProofDeadlineAt > :now "
                                + "AND r.paymentProofDeadlineAt <= :windowEnd "
                                + "AND r.paymentReceiptFile IS NULL "
                                + "AND r.pendingPaymentProofEmailSent = FALSE",
                        Reservation.class)
                .setParameter("status", Reservation.Status.PENDING)
                .setParameter("now", now)
                .setParameter("windowEnd", windowEnd)
                .getResultList();
    }

    @Override
    public List<Reservation> findReservationsWithDuePendingRefundProof(final OffsetDateTime now) {
        final int leadHours = Math.max(1, paymentProofReminderLeadHours);
        final OffsetDateTime windowEnd = now.plusHours(leadHours);
        return em.createQuery(
                        "FROM Reservation r "
                                + ReservationQueries.FETCH_RESERVATION_CAR_CATALOG_FOR_MAIL
                                + "WHERE r.paymentRefundRequired = TRUE "
                                + "AND r.paymentRefundReceiptFile IS NULL "
                                + "AND r.refundProofDeadlineAt IS NOT NULL "
                                + "AND r.refundProofDeadlineAt > :now "
                                + "AND r.refundProofDeadlineAt <= :windowEnd "
                                + "AND r.pendingRefundEmailSent = FALSE "
                                + "AND r.status IN :statuses",
                        Reservation.class)
                .setParameter("now", now)
                .setParameter("windowEnd", windowEnd)
                .setParameter("statuses", ReservationQueries.REFUND_ELIGIBLE_CANCELLED_STATUSES)
                .getResultList();
    }
}
