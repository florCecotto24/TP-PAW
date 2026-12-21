package ar.edu.itba.paw.services.reservation;


import java.util.Optional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.dto.file.BinaryContent;

/**
 * Money side of the reservation lifecycle: rider payment receipts, owner refund proofs,
 * the scheduled jobs that chase missing payment / refund evidence, and the owner blocking
 * sweep triggered by overdue refunds. The rest of the rental flow lives in
 * {@link ReservationWorkflowService}.
 *
 * <p>The legacy {@link ReservationService} facade still exposes this surface to existing
 * callers; new consumers should depend on this interface directly.
 */
public interface ReservationPaymentService {

    /**
     * Rider stores or replaces the payment receipt of a pending reservation; validates rider, state and size
     * policy, and the same as booking: the rider is not blocked, the car is still ACTIVE and its owner is not
     * blocked. The reservation stays pending: {@link #acceptWithPaymentReceipt} confirms the payment.
     *
     * @return true when the reservation had no receipt before
     * @throws ar.edu.itba.paw.exception.reservation.RiderReservationException when the file is invalid
     * @throws ar.edu.itba.paw.exception.reservation.ReservationNotFoundException when the reservation is not
     *         one of the rider, or its car or rider no longer exists
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the rider or the
     *         owner is blocked
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when the reservation is not
     *         pending, its payment deadline passed or the car is no longer ACTIVE
     */
    boolean attachPaymentReceipt(long riderId, long reservationId, String originalFilename, String contentType, byte[] data);

    /**
     * Rider confirms the payment of a pending reservation with the receipt already stored: the reservation is
     * accepted and both parties are notified. The rider, the car and its owner are checked as in
     * {@link #attachPaymentReceipt}.
     *
     * @return the accepted reservation
     * @throws ar.edu.itba.paw.exception.reservation.ReservationNotFoundException when the reservation is not
     *         one of the rider, or its car or rider no longer exists
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the rider or the
     *         owner is blocked
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when the reservation is not
     *         pending, has no receipt, its payment deadline passed or the car is no longer ACTIVE
     */
    Reservation acceptWithPaymentReceipt(long riderId, long reservationId);

    /**
     * Payment proof if the viewer is the rider or the owner of the car and the reservation has
     * an associated file.
     */
    Optional<StoredFile> findPaymentReceiptForParticipant(long userId, long reservationId);

    /**
     * Same scoping as {@link #findPaymentReceiptForParticipant} but returns a detached
     * {@link BinaryContent} value object so download endpoints don't leak the JPA entity.
     */
    Optional<BinaryContent> findPaymentReceiptContentForParticipant(long userId, long reservationId);

    /**
     * Admin download of the payment receipt linked to the reservation, without participant scoping.
     */
    Optional<BinaryContent> findPaymentReceiptContentForAdmin(long reservationId);

    /**
     * Owner stores or replaces the refund transfer proof of a cancelled reservation that owes a refund. The
     * rider is notified of the first one, and an owner blocked for overdue refunds is unblocked once none is
     * owed any more.
     *
     * @return true when the reservation had no refund receipt before
     */
    boolean attachRefundReceiptByOwner(long ownerUserId, long reservationId, String originalFilename, String contentType, byte[] data);

    /** Refund receipt file when the viewer is rider or owner on a cancelled reservation that has one. */
    Optional<StoredFile> findRefundReceiptForParticipant(long userId, long reservationId);

    /**
     * Same scoping as {@link #findRefundReceiptForParticipant} but returns a detached
     * {@link BinaryContent} value object so download endpoints don't leak the JPA entity.
     */
    Optional<BinaryContent> findRefundReceiptContentForParticipant(long userId, long reservationId);

    /**
     * Admin download of the refund receipt linked to the reservation, without participant scoping.
     */
    Optional<BinaryContent> findRefundReceiptContentForAdmin(long reservationId);

    /**
     * Batch job for the pending reservations whose payment-proof deadline passed: cancels those without a
     * receipt, accepts those whose receipt was stored but never confirmed, and notifies.
     */
    void cancelExpiredPendingPaymentReservations();

    /**
     * Scheduled job: sends payment-proof deadline reminders to riders whose deadline falls
     * within the configured lead window.
     */
    int dispatchDuePaymentProofReminderEmails();

    /**
     * Scheduled job: reminds the host to upload refund transfer proof before the deadline
     * (same lead window as payment proof reminders).
     */
    int dispatchDueRefundProofReminderEmails();

    /**
     * Scheduled job: blocks owners whose refund-proof deadlines have already lapsed without an
     * uploaded receipt. Idempotent — owners already blocked are skipped. A single email is
     * enqueued per newly-blocked owner with the full list of overdue reservations.
     */
    int sweepRefundOverdueAndBlockOwners();

    /**
     * Batch job: lifts the {@code REFUND_OVERDUE} block of every owner who no longer owes an overdue refund
     * proof. Returns how many it unblocked.
     */
    int unblockOwnersWithoutOverdueRefundProof();

    /**
     * Queues the "you must upload a refund receipt within X" email for the owner of
     * {@code reservation}. Called by {@link ReservationWorkflowService#cancelReservationAsParticipant}
     * the first time a confirmed reservation flips to a refund-required cancellation. Pass
     * {@code dueReminder=true} from the reminder sweep to render the reminder copy variant.
     */
    void sendOwnerRefundProofObligationEmail(Reservation reservation, boolean dueReminder);
}
