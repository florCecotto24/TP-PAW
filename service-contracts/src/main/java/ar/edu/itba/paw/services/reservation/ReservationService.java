package ar.edu.itba.paw.services.reservation;


import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.reservation.ReservationParticipantRole;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.dto.reservation.BlockingReservationProjection;
import ar.edu.itba.paw.models.dto.reservation.PaymentConfirmation;
import ar.edu.itba.paw.models.dto.reservation.ReceiptAttachment;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;

/**
 * Reservation lifecycle, pricing, participant checks, and mail side effects. The implementation uses only
 * {@code ReservationDao}; user and car data are resolved through peer services.
 */
public interface ReservationService {

    /**
     * Loads a reservation by id when present (no participant check), with rider/car/owner/catalog
     * {@code JOIN FETCH}ed so callers (REST mapping, mail after TX close) can navigate the graph
     * without LazyInitializationException.
     */
    Optional<Reservation> getReservationById(long id);

    /** Reservation row only if {@code riderId} is the rider on that reservation. */
    Optional<Reservation> getRiderReservationById(long riderId, long reservationId);

    /** Reservation row only if {@code ownerId} owns the car tied to that reservation. */
    Optional<Reservation> getOwnerReservationById(long ownerId, long reservationId);

    /**
     * Whether {@code riderId} has any reservation (any status) for {@code carId}.
     * Lets reservation riders follow {@code links.car} when the car is no longer publicly listed.
     */
    boolean existsRiderReservationForCar(long riderId, long carId);

    /**
     * Whether a reservation that was not cancelled has one of these users as rider and the other as the car's
     * owner. It is what lets each of them read the other's contact details: cancelling a request right after
     * making it does not keep them.
     */
    boolean existsReservationBetween(long userId, long otherUserId);

    /** Paginated rider “my reservations” cards from sanitized criteria. */
    Page<ReservationCard> getRiderReservationCards(ReservationSearchCriteria criteria);

    /** Paginated owner “my reservations” cards from sanitized criteria. */
    Page<ReservationCard> getOwnerReservationCards(ReservationSearchCriteria criteria);

    /**
     * Builds {@link ReservationSearchCriteria} from list/search parameters (filters, sort,
     * page index and page size supplied by the caller). Pass {@code carId} to restrict to a
     * single car (owner hub); pass {@code null} for all cars.
     */
    ReservationSearchCriteria buildReservationSearchCriteria(
            Long ownerId,
            Long riderId,
            List<Car.Type> category,
            List<Car.Transmission> transmission,
            List<Car.Powertrain> powertrain,
            BigDecimal priceMin,
            BigDecimal priceMax,
            List<String> rating,
            List<Reservation.Status> statusFilter,
            int page,
            int pageSize,
            String sort,
            String textQuery,
            Long carId);

    /**
     * Normalizes a client-supplied total string (digits and optional single decimal point); empty when invalid.
     */
    Optional<String> normalizeClientReservationTotal(String reservationTotal);

    /**
     * Formatted total for UI when {@code carId} and wall-local range parse; uses car availability day price.
     */
    Optional<String> reservationTotalDisplayByCar(Long carId, String fromDateTime, String untilDateTime);

    /**
     * Rider reservation from the web form: validate {@code riderId}, car/dates/availability, then create the reservation.
     *
     * @throws ar.edu.itba.paw.exception.reservation.RiderReservationException for invalid dates or times
     *         (message key in {@link ar.edu.itba.paw.exception.MessageKeys})
     * @throws ar.edu.itba.paw.exception.reservation.ReservationNotFoundException when the car or the rider does
     *         not exist
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the rider or the owner
     *         is blocked, the rider owns the car or lacks the documents to reserve
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when the car is not ACTIVE or
     *         the interval overlaps existing reservations
     */
    Reservation submitRiderReservationByCar(
            long riderId,
            long carId,
            Long availabilityId,
            String fromDateTime,
            String untilDateTime);

    /**
     * Rider-driven edit of the rental period of an unpaid pending reservation. Re-validates the new
     * window like a fresh submission (date order, pickup not in the past, configured pickup lead,
     * fits within the car's offered availability, handover times match the effective availability,
     * billable days within {@link #getConfiguredMaxReservationBillableDays}, billable days {@code >=}
     * the car's minimum rental days, no overlap with other blocking reservations), re-computes the
     * total price from the per-day plan, replaces the covering availability links and resets the
     * payment-proof deadline relative to the moment of the edit.
     *
     * @throws ar.edu.itba.paw.exception.reservation.RiderReservationException for invalid dates or times
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the owner is blocked
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when the reservation can no
     *         longer be edited or the new interval overlaps another blocking reservation for the same car
     */
    Reservation editPendingReservationByRider(
            long riderId,
            long reservationId,
            String fromDateTime,
            String untilDateTime);

    /** Total price for the car and UTC interval using configured billable-day rules; empty when inputs are invalid. */
    Optional<BigDecimal> calculateTotalByCar(long carId, OffsetDateTime startDate, OffsetDateTime endDate);

    /** Inclusive billable rental days from pickup/return instants in the wall zone (at least one when valid). */
    long calculateBillableDays(OffsetDateTime startDate, OffsetDateTime endDate);

    /**
     * Rider or owner may cancel {@code PENDING} without payment receipt, or either may cancel {@code ACCEPTED}
     * before pickup ({@code start_date}). Confirmed cancellations with a prior payment receipt require the owner to
     * upload a refund proof (see refund columns). Other states are rejected.
     */
    Optional<Reservation> cancelReservationAsParticipant(long userId, long reservationId);

    /**
     * Role-scoped variant of {@link #cancelReservationAsParticipant(long, long)} that performs the access
     * pre-check internally, eliminating the double {@code getOwnerReservationById}/{@code getRiderReservationById}
     * call that controllers used to do before invoking the cancel API.
     *
     * @param viewerUserId  id of the signed-in user attempting the cancellation
     * @param reservationId reservation primary key
     * @param viewerRole    the hat the viewer wears for this request
     * @return the cancelled reservation row (with refreshed state)
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the reservation does not
     *         exist or the user is not a participant under {@code viewerRole}
     * @throws ar.edu.itba.paw.exception.reservation.ReservationCancelNotAllowedException when the reservation exists
     *         and the viewer has access but the current state does not allow self-cancellation
     */
    Reservation cancelReservationAsParticipantScoped(
            long viewerUserId, long reservationId, ReservationParticipantRole viewerRole);

    /**
     * Applies all fields present in a {@code PATCH /reservations/{id}} body inside one transaction.
     * {@code status} is {@code accepted} (the rider confirms the payment with the stored receipt) or a
     * cancellation.
     */
    Reservation patchReservation(
            long viewerUserId,
            long reservationId,
            Reservation.Status status,
            Boolean carReturned,
            String fromDateTimeWall,
            String untilDateTimeWall);

    /**
     * Batch job for the pending reservations whose payment-proof deadline passed: cancels those without a
     * receipt, accepts those whose receipt was stored but never confirmed, and notifies.
     */
    void cancelExpiredPendingPaymentReservations();

    /**
     * Batch job: transitions {@link Reservation.Status#ACCEPTED} reservations to
     * {@link Reservation.Status#STARTED} once their pickup {@code start_date} is reached (UTC).
     */
    int transitionAcceptedReservationsToStarted();

    /**
     * Batch job: finishes the {@link Reservation.Status#STARTED} reservations whose planned return passed more
     * than {@code app.reservation.auto-finish-days-after-end} days ago, without marking the return.
     */
    int finishOverdueStartedReservations();

    /**
     * Rider stores or replaces the payment receipt of a pending reservation; validates rider, state and size
     * policy. The reservation stays pending until the rider confirms the payment.
     *
     * @return true when the reservation had no receipt before
     */
    boolean attachPaymentReceipt(long riderId, long reservationId, String originalFilename, String contentType, byte[] data);

    /**
     * Payment proof if the user is the rider or the owner of the car and the reservation has an associated file.
     */
    Optional<StoredFile> findPaymentReceiptForParticipant(long userId, long reservationId);

    /** {@link BinaryContent} variant of {@link #findPaymentReceiptForParticipant} for download endpoints (issue #16). */
    Optional<BinaryContent> findPaymentReceiptContentForParticipant(long userId, long reservationId);

    /** Admin download of the payment receipt without participant scoping. */
    Optional<BinaryContent> findPaymentReceiptContentForAdmin(long reservationId);

    /**
     * Owner stores or replaces the refund transfer proof of a cancelled reservation that owes a refund.
     *
     * @return true when the reservation had no refund receipt before
     */
    boolean attachRefundReceiptByOwner(long ownerUserId, long reservationId, String originalFilename, String contentType, byte[] data);

    /** Refund receipt file when the viewer is rider or owner on a cancelled reservation that has one. */
    Optional<StoredFile> findRefundReceiptForParticipant(long userId, long reservationId);

    /** {@link BinaryContent} variant of {@link #findRefundReceiptForParticipant} for download endpoints (issue #16). */
    Optional<BinaryContent> findRefundReceiptContentForParticipant(long userId, long reservationId);

    /** Admin download of the refund receipt without participant scoping. */
    Optional<BinaryContent> findRefundReceiptContentForAdmin(long reservationId);

    /** Minimum hours between "now" and the pickup ({@code app.reservation.pickup-lead-hours}). */
    int getConfiguredPickupLeadHours();

    /** Hours to upload payment proof after creating a pending reservation ({@code app.reservation.payment-proof-deadline-hours}). */
    int getConfiguredPaymentProofDeadlineHours();

    /** Owner car detail: paginated reservation cards for one car, optional status filter token. */
    Page<ReservationCard> getCarReservationCards(long ownerId, long carId, int page, int pageSize, String statusFilter);

    /** Counts reservations per status bucket for the owner's car dashboard charts. */
    Map<String, Long> countCarReservationsByStatus(long ownerId, long carId);

    /** Sum of {@code total_price} for reservations in {@code accepted}, {@code started}, or {@code finished} states (car-centric). */
    BigDecimal getCarTotalEarnings(long ownerId, long carId);

    /** Sum of {@code total_price} for reservations in {@code accepted} or {@code started} states (in-flight revenue). */
    BigDecimal getCarPendingEarnings(long ownerId, long carId);

    /** Sum of billable days across {@code finished} reservations for that car (owner analytics). */
    long getCarTotalDaysRented(long ownerId, long carId);

    /** Count of reservations for that car whose {@code created_at} falls in the current UTC calendar month. */
    long getCarReservationsThisMonth(long ownerId, long carId);

    /**
     * Earliest {@code start_date} of an {@code accepted} or {@code started} reservation on that car strictly after
     * {@code now} (UTC), if any.
     */
    Optional<OffsetDateTime> getCarNextReservationDate(long ownerId, long carId);

    /**
     * Owner confirms vehicle returned after checkout; irreversible. When both return and payment approval hold,
     * {@code status} becomes {@code finished}, otherwise {@code accepted}/{@code started}.
     */
    void markCarReturnedByOwner(long ownerUserId, long reservationId);

    /** Hours before {@code end_date} to email the rider to return the vehicle ({@code app.reservation.return-reminder-hours-before-checkout}). */
    int getConfiguredReturnReminderHoursBeforeCheckout();

    /** Max inclusive billable days for one reservation ({@code app.reservation.max-billable-days}). */
    int getConfiguredMaxReservationBillableDays();

    /** Scheduled job: reminder email to the rider the day before pickup. */
    int dispatchReservationReminderEmails();

    /** Scheduled job: reminder email to return the car (within configured hours before checkout). */
    int dispatchReturnReminderEmails();

    /** Scheduled job: email at checkout if the car was not marked returned. */
    int dispatchReturnCheckoutEmails();

    /** Scheduled job: invite the rider to leave an optional review after the rental period. */
    int dispatchRiderReviewInviteEmails();

    /**
     * Scheduled job: closes stale reviews by inserting a null/commentless "skipped" review row. Rider
     * window starts at the reservation {@code endDate}; owner window starts at the moment the owner
     * marked the car returned. Window length is {@code app.reservation.review-auto-skip-days} (a value
     * less than 1 disables the job). Idempotent — a reservation with an existing review on that side
     * is skipped, and any per-row failure is logged and the loop continues.
     */
    int dispatchReviewAutoSkips();

    /**
     * Scheduled job: sends payment-proof deadline reminders to riders whose deadline falls within the configured lead
     * window ({@code app.reservation.payment-proof-reminder-lead-hours}).
     */
    int dispatchDuePaymentProofReminderEmails();

    /**
     * Scheduled job: reminds the host to upload refund transfer proof before the deadline (same lead window as payment
     * proof reminders).
     */
    int dispatchDueRefundProofReminderEmails();

    /**
     * Scheduled job: blocks owners whose refund-proof deadlines have already lapsed without an uploaded receipt.
     * Idempotent — owners already blocked are skipped. A single email is enqueued per newly-blocked owner with
     * the full list of overdue reservations.
     */
    int sweepRefundOverdueAndBlockOwners();

    /**
     * Reservations in {@code pending}, {@code accepted}, or {@code started} for one car (availability overlap checks).
     */
    List<BlockingReservationProjection> findBlockingReservationsByCarId(long carId);

    /**
     * Batch variant of {@link #findBlockingReservationsByCarId(long)} returning blocking
     * reservations for many cars at once, indexed by car id. Cars without any blocking
     * reservation are absent from the returned map. Used by schedulers / batch flows so the
     * caller does not issue one query per car.
     */
    Map<Long, List<BlockingReservationProjection>> findBlockingReservationsByCarIds(Collection<Long> carIds);

    /**
     * Same as {@link #findBlockingReservationsByCarId(long)} but excludes the reservation whose id
     * matches {@code excludingReservationId}. Used to recompute the bookable wall-day calendar for the
     * rider-side reservation edit flow (the reservation under edit must not subtract days from its
     * own bookable window).
     */
    List<BlockingReservationProjection> findBlockingReservationsByCarIdExcluding(
            long carId, long excludingReservationId);

    /**
     * Blocking reservations for {@code carId} whose date range intersects {@code [from, to)} (UTC).
     * Used by the owner availability-edit flow to decide whether withdrawing a set of days would
     * conflict with an already-active reservation.
     */
    List<BlockingReservationProjection> findBlockingReservationsByCarIdInRange(
            long carId, OffsetDateTime from, OffsetDateTime to);

    /**
     * Reservations whose pickup {@code start_date} lies in {@code [from, to)} (UTC), for the day-before reminder
     * scheduled job.
     */
    List<Reservation> findReminderReservations(OffsetDateTime from, OffsetDateTime to);

    // -----------------------------------------------------------------------------------------------------------
    // Admin-orchestrated read of reservation rows.
    //
    // Exists so that {@link AdminService} can list every reservation in the system without bypassing the layering
    // rule "each service may only call its own DAO".
    // -----------------------------------------------------------------------------------------------------------

    /** Admin-only: paginated list of every reservation in the system as display cards (filters/sort applied). */
    Page<ReservationCard> findAllReservationCards(ReservationSearchCriteria criteria);

    /** Teaser projection for a single reservation (summary MIME on item GET). */
    Optional<ReservationCard> findReservationCardById(long reservationId);

    /**
     * Identifiers of reservations whose refund-proof deadline has lapsed for {@code ownerUserId} (no receipt yet).
     * Used by the navbar blocked-account banner to deep-link the CTA at the single reservation when only one
     * is pending. Ordered by deadline ascending (most overdue first).
     */
    List<Long> findOverdueRefundProofReservationIdsForOwner(long ownerUserId);

    /**
     * Batch variant of {@link #findOverdueRefundProofReservationIdsForOwner} for admin user pages.
     */
    Map<Long, List<Long>> findOverdueRefundProofReservationIdsByOwnerIds(Collection<Long> ownerUserIds);

    /**
     * Reservation ids belonging to {@code ownerUserId} that still require a refund proof upload (no receipt
     * yet), independently of whether the deadline has lapsed. Used by owner-side hub views to render a
     * per-reservation "you must upload a refund receipt" badge.
     */
    Set<Long> findOwnerReservationIdsRequiringRefundProof(long ownerUserId);

    /**
     * Car ids of {@code ownerUserId} that have at least one reservation still requiring a refund proof.
     * Used by the {@code /my-cars} grid to surface a per-car "you have a reservation requiring a refund
     * receipt" badge regardless of whether the owner is already blocked.
     */
    Set<Long> findOwnerCarIdsWithReservationRequiringRefundProof(long ownerUserId);

    // -----------------------------------------------------------------------------------------------------------
    // Sub-service-orchestrated operations on reservation rows.
    //
    // These methods exist so that {@link ReservationQueryService}, {@link ReservationWorkflowService},
    // {@link ReservationPaymentService}, and {@link ReservationLifecycleSchedulerService} can mutate / read
    // reservation rows without bypassing the layering rule "each ServiceImpl may only call its own DAO".
    // They are intentionally narrow pass-throughs to {@code ReservationDao} (no business rules, no policy
    // checks, no side effects). The calling sub-service owns those concerns.
    // -----------------------------------------------------------------------------------------------------------

    /** Returns true if any blocking reservation for the car overlaps the given range. */
    boolean hasActiveOverlapByCar(long carId, OffsetDateTime startDate, OffsetDateTime endDate);

    /**
     * Same overlap check as {@link #hasActiveOverlapByCar} ignoring the reservation under edit.
     * Used by the rider edit flow so the reservation under edit does not collide with itself.
     */
    boolean hasActiveOverlapByCarExcluding(
            long carId, OffsetDateTime startDate, OffsetDateTime endDate, long excludingReservationId);

    /** Creates a reservation row for {@code carId} with the given dates / status / pricing / deadline. */
    Reservation createReservationForCar(
            long riderId,
            long carId,
            OffsetDateTime startDate,
            OffsetDateTime endDate,
            Reservation.Status status,
            BigDecimal totalPrice,
            OffsetDateTime paymentProofDeadlineAt);

    /** Updates {@code status} for the reservation row (lower-case string token). Returns rows affected. */
    int updateReservationStatus(long reservationId, String status);

    /**
     * Rider-driven edit of a pending unpaid reservation row: replaces the rental period and total price; the
     * payment-proof deadline is kept, so editing never extends the hold. Returns 0 when the row does not
     * exist, is not owned by {@code riderId}, has already attached a payment receipt, has left
     * {@code PENDING} or its payment-proof deadline has passed.
     */
    int updateRiderPendingReservationPeriod(
            long reservationId,
            long riderId,
            OffsetDateTime newStartDate,
            OffsetDateTime newEndDate,
            BigDecimal newTotalPrice);

    /**
     * Participant cancellation row mutation. The refund obligation is decided on the locked row (the rider
     * paid), never by the caller; {@code refundProofDeadlineIfPaid} is used only when a refund is required.
     * Returns rows affected.
     */
    int updateParticipantCancellationWithRefundMeta(
            long reservationId,
            String statusLower,
            OffsetDateTime refundProofDeadlineIfPaid);

    /**
     * Admin car-pause cascade cancellation. The refund obligation is decided on the locked row;
     * {@code refundProofDeadlineIfPaid} is used only when a refund is required. Returns rows affected.
     */
    int applyAdminCarPauseCancellation(long reservationId, OffsetDateTime refundProofDeadlineIfPaid);

    /**
     * The reservations of {@code carId} an admin pause cancels (pending or accepted), with the rider, the car,
     * its owner, model and brand loaded for the cancellation mails.
     */
    List<Reservation> findReservationsCancelledByAdminPause(long carId);

    /** Marks the car as returned and transitions status to {@code finished} when the gate holds. */
    int markCarReturned(long reservationId, long ownerUserId);

    /** Stores or replaces the payment receipt of a pending reservation; the status does not change. */
    ReceiptAttachment attachPaymentReceipt(long reservationId, long riderId, long storedFileId, OffsetDateTime now);

    /** Moves a pending reservation with a payment receipt to {@code accepted}. */
    PaymentConfirmation acceptWithPaymentReceipt(long reservationId, long riderId, OffsetDateTime now);

    /** Stores or replaces the refund receipt of a cancelled-with-refund reservation. */
    ReceiptAttachment attachRefundReceipt(long reservationId, long ownerUserId, long storedFileId, OffsetDateTime now);

    /** Pending reservations whose payment-proof deadline has lapsed (UTC). */
    List<Reservation> findPendingPaymentPastDeadline(OffsetDateTime now);

    /**
     * Payment-proof deadline sweep: cancels only when still {@code pending} without receipt.
     * Returns 0 when the rider confirmed the payment or stored a receipt in the meantime.
     */
    int cancelPendingMissingPaymentProofIfEligible(long reservationId, OffsetDateTime now);

    /**
     * Payment-proof deadline sweep: accepts a row still {@code pending} past its deadline whose receipt was
     * stored in time but never confirmed. Returns 0 otherwise.
     */
    int acceptPendingWithPaymentReceiptPastDeadline(long reservationId, OffsetDateTime now);

    /**
     * {@link Reservation.Status#ACCEPTED} reservations whose pickup {@code start_date} is on or before {@code now}
     * (UTC).
     */
    List<Long> findAcceptedReservationIdsWithStartOnOrBefore(OffsetDateTime now);

    /**
     * When still {@link Reservation.Status#ACCEPTED} and {@code startDate <= now}, sets
     * {@link Reservation.Status#STARTED}. Returns rows updated (0 or 1).
     */
    int transitionAcceptedToStartedIfDue(long reservationId, OffsetDateTime now);

    /** {@link Reservation.Status#STARTED} reservations whose planned return is on or before {@code cutoff}. */
    List<Long> findStartedReservationIdsWithEndOnOrBefore(OffsetDateTime cutoff);

    /**
     * When still {@link Reservation.Status#STARTED} and {@code endDate <= cutoff}, sets
     * {@link Reservation.Status#FINISHED}, leaving the return unmarked. Returns rows updated (0 or 1).
     */
    int finishStartedIfOverdue(long reservationId, OffsetDateTime cutoff, OffsetDateTime now);

    /** Reservations that should receive the return-reminder email within the configured hours-before-checkout. */
    List<Reservation> findReservationsForReturnReminderEmail(OffsetDateTime now, int hoursBeforeCheckout);

    /** Reservations that should receive the checkout email (end_date reached, no return yet). */
    List<Reservation> findReservationsForReturnCheckoutEmail(OffsetDateTime now);

    /** Reservations that should receive the rider-review invite email. */
    List<Reservation> findReservationsForRiderReviewInviteEmail(OffsetDateTime now);

    /** Reservations whose rider review window has lapsed without a review. Used by the auto-skip scheduler. */
    List<Reservation> findReservationsForRiderReviewAutoSkip(OffsetDateTime now, OffsetDateTime endDateCutoff);

    /** Reservations whose owner review window has lapsed without a review. Used by the auto-skip scheduler. */
    List<Reservation> findReservationsForOwnerReviewAutoSkip(OffsetDateTime now, OffsetDateTime carReturnedAtCutoff);

    /** Locks the reservation row until the transaction ends and re-reads it. */
    void lockReservation(long reservationId);

    /** Sets {@code return_reminder_email_sent} iff unset and the reservation is still active. Returns rows updated (0 or 1). */
    int claimReturnReminderEmailSent(long reservationId);

    /** Sets {@code pickup_reminder_email_sent} iff unset and the reservation is still accepted. Returns rows updated (0 or 1). */
    int claimPickupReminderEmailSent(long reservationId);

    /** Sets {@code return_checkout_email_sent} iff unset and the reservation is still active and the car was not returned. Returns rows updated (0 or 1). */
    int claimReturnCheckoutEmailSent(long reservationId);

    /** Sets {@code rider_review_invite_email_sent} iff unset and the reservation can still be reviewed by the rider. Returns rows updated (0 or 1). */
    int claimRiderReviewInviteEmailSent(long reservationId);

    /** Reservations whose payment-proof deadline falls inside the reminder lead window. */
    List<Reservation> findReservationsWithDuePendingPaymentProof(OffsetDateTime now);

    /** Sets {@code pending_paymentproof_email_sent} iff unset and the reservation is still pending without a receipt. Returns rows updated (0 or 1). */
    int claimPendingPaymentProofEmailSent(long reservationId);

    /** Reservations whose refund-proof deadline falls inside the reminder lead window. */
    List<Reservation> findReservationsWithDuePendingRefundProof(OffsetDateTime now);

    /** Sets {@code pending_refund_email_sent} iff unset and the reservation still owes the refund receipt. Returns rows updated (0 or 1). */
    int claimPendingRefundEmailSent(long reservationId);

    /** Reservations whose refund-proof deadline has already lapsed without an uploaded receipt. */
    List<Reservation> findReservationsWithOverdueRefundProof(OffsetDateTime now);

    /** Count of pending refund proofs (deadline already lapsed, no receipt) belonging to the cars of {@code ownerUserId}. */
    long countOverdueRefundProofsForOwner(long ownerUserId, OffsetDateTime now);

    /** Owners blocked for {@code REFUND_OVERDUE} who no longer owe an overdue refund proof. */
    List<Long> findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(OffsetDateTime now);

    /**
     * Batch job: lifts the {@code REFUND_OVERDUE} block of every owner who no longer owes an overdue refund
     * proof. Returns how many it unblocked.
     */
    int unblockOwnersWithoutOverdueRefundProof();

    /**
     * Whether {@code userId}, as rider or as car owner, takes part in a reservation that is still running
     * (PENDING, ACCEPTED or STARTED) or in a cancelled one whose refund receipt is still missing.
     * Such an account cannot be deleted.
     */
    boolean hasActiveReservationsOrPendingRefunds(long userId);

    /** Entities whose refund-proof deadline has lapsed without a receipt for {@code ownerUserId}, ordered by deadline ascending. */
    List<Reservation> findOverdueRefundProofReservationsForOwner(long ownerUserId, OffsetDateTime now);

    /** Reservations of {@code ownerUserId} that still require a refund-proof upload (no receipt yet). */
    List<Reservation> findReservationsRequiringRefundProofForOwner(long ownerUserId);

    /** Sum of {@code total_price} for reservations in the given statuses, scoped to a car. */
    BigDecimal sumCarRevenueByStatuses(long ownerId, long carId, Collection<String> statuses);

    /** Count of reservations for a car created within {@code [from, until)}. */
    long countCarReservationsCreatedBetween(long ownerId, long carId, OffsetDateTime from, OffsetDateTime until);

    /** Earliest {@code start_date} of an accepted/started reservation on the car strictly after {@code after}. */
    Optional<OffsetDateTime> findCarNextActiveReservationDate(long ownerId, long carId, OffsetDateTime after);

    /**
     * Start/end bounds of finished reservations for the car (owner analytics).
     * Each element is {@code [startDate, endDate]} — no full entity graph.
     */
    List<OffsetDateTime[]> findCarFinishedReservationBounds(long ownerId, long carId);

    /** Sum of wall-zone billable days across finished reservations for the car. */
    long sumCarFinishedBillableDays(long ownerId, long carId);
}
