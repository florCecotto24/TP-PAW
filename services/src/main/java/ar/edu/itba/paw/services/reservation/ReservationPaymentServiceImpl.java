package ar.edu.itba.paw.services.reservation;


import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.reservation.ReservationConflictException;
import ar.edu.itba.paw.exception.reservation.ReservationNotFoundException;
import ar.edu.itba.paw.exception.reservation.RiderReservationException;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.dto.reservation.PaymentConfirmation;
import ar.edu.itba.paw.models.dto.reservation.ReceiptAttachment;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.models.util.media.BinaryMagicBytes;
import ar.edu.itba.paw.policy.PaymentReceiptUploadPolicy;
import ar.edu.itba.paw.util.ReservationMailComposer;
import ar.edu.itba.paw.util.ReservationServiceSupport;

import ar.edu.itba.paw.services.file.StoredFileService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.user.UserService;
/**
 * Money side of the reservation lifecycle: rider payment receipt uploads, owner refund
 * receipt uploads, the reminder jobs that chase missing receipts, the sweep that cancels
 * reservations whose payment-proof deadline lapsed, and the refund-overdue sweep that blocks
 * owners. Read queries come from {@link ReservationQueryService}; emails from
 * {@link ReservationMailComposer}.
 *
 * <p>Architectural rule: this service no longer touches {@code ReservationDao} — row reads
 * and mutations are funneled through {@link ReservationService} (the sole DAO owner).</p>
 */
@Service
public class ReservationPaymentServiceImpl implements ReservationPaymentService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReservationPaymentServiceImpl.class);

    private final ReservationService reservationService;
    private final UserService userService;
    private final StoredFileService storedFileService;
    private final PaymentReceiptUploadPolicy paymentReceiptUploadPolicy;
    private final ReservationServiceSupport support;
    private final ReservationQueryService queryService;
    private final ReservationMailComposer mailComposer;
    private final ExpiredPaymentProofRowCanceller expiredPaymentProofRowCanceller;
    private final ReservationSweepRowProcessor sweepRowProcessor;
    private final Clock clock;
    private final ReservationBookingChecks bookingChecks;

    @Autowired
    public ReservationPaymentServiceImpl(
            @Lazy final ReservationService reservationService,
            final UserService userService,
            final CarService carService,
            final StoredFileService storedFileService,
            final PaymentReceiptUploadPolicy paymentReceiptUploadPolicy,
            final ReservationServiceSupport support,
            final ReservationQueryService queryService,
            final ReservationMailComposer mailComposer,
            final ExpiredPaymentProofRowCanceller expiredPaymentProofRowCanceller,
            final ReservationSweepRowProcessor sweepRowProcessor,
            final Clock clock) {
        this.reservationService = reservationService;
        this.userService = userService;
        this.storedFileService = storedFileService;
        this.paymentReceiptUploadPolicy = paymentReceiptUploadPolicy;
        this.support = support;
        this.queryService = queryService;
        this.mailComposer = mailComposer;
        this.expiredPaymentProofRowCanceller = expiredPaymentProofRowCanceller;
        this.sweepRowProcessor = sweepRowProcessor;
        this.clock = clock;
        this.bookingChecks = new ReservationBookingChecks(userService, carService);
    }

    // ---------------------------------------------------------------------------------------
    // Payment proof expiration sweep
    // ---------------------------------------------------------------------------------------

    /**
     * Resolves the pending reservations past their payment-proof deadline: one without receipt is cancelled,
     * one whose receipt was stored in time but never confirmed is accepted. Deliberately NOT
     * {@code @Transactional}: each row is resolved in its OWN transaction through
     * {@link ExpiredPaymentProofRowCanceller} (propagation {@code REQUIRES_NEW}), so one failing row can no
     * longer roll back the whole batch and the per-row lock is released promptly. The emails are sent AFTER
     * the per-row commit, each guarded by its own try/catch, so a mail failure neither rolls back the
     * (already committed) row nor aborts the sweep, and no email goes out for a row that rolled back.
     */
    @Override
    public void cancelExpiredPendingPaymentReservations() {
        final OffsetDateTime now = OffsetDateTime.now(clock);
        int cancelled = 0;
        int accepted = 0;
        for (final Reservation r : reservationService.findPendingPaymentPastDeadline(now)) {
            final Optional<Reservation> refreshedOpt;
            final Optional<Reservation> acceptedOpt;
            try {
                refreshedOpt = expiredPaymentProofRowCanceller.cancelExpiredReservation(r.getId(), now);
                acceptedOpt = refreshedOpt.isPresent()
                        ? Optional.empty()
                        : expiredPaymentProofRowCanceller.acceptExpiredReservationWithReceipt(r.getId(), now);
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(r.getId())
                        .log("Failed to resolve expired pending reservation (reservation id={})");
                continue;
            }
            if (acceptedOpt.isPresent()) {
                accepted++;
                final Reservation acceptedReservation = acceptedOpt.get();
                mailComposer.sendOwnerPaymentProofReceived(
                        acceptedReservation.getId(), acceptedReservation.getRiderId(), acceptedReservation);
                mailComposer.sendRiderReservationConfirmedAfterPaymentProof(
                        acceptedReservation.getRiderId(), acceptedReservation);
                continue;
            }
            if (refreshedOpt.isEmpty()) {
                continue;
            }
            cancelled++;
            final Reservation refreshed = refreshedOpt.get();
            try {
                mailComposer.sendCancellationEmail(refreshed, true);
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(refreshed.getId())
                        .log("Failed to send expiration cancellation email (reservation id={})");
            }
        }
        LOGGER.atInfo().addArgument(cancelled).addArgument(accepted)
                .log("Payment proof deadline sweep: cancelled {} and accepted {} pending reservation(s)");
    }

    // ---------------------------------------------------------------------------------------
    // Payment receipt upload
    // ---------------------------------------------------------------------------------------

    @Override
    @Transactional
    public boolean attachPaymentReceipt(
            final long riderId,
            final long reservationId,
            final String originalFilename,
            final String contentType,
            final byte[] data) {
        validateReceiptUpload(originalFilename, contentType, data, MessageKeys.RESERVATION_PAYMENT_RECEIPT_INVALID,
                MessageKeys.RESERVATION_PAYMENT_RECEIPT_TOO_LARGE);
        final Reservation r = queryService.getRiderReservationById(riderId, reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND));
        final OffsetDateTime now = OffsetDateTime.now(clock);
        if (r.getPaymentProofDeadlineAt().isPresent() && now.isAfter(r.getPaymentProofDeadlineAt().get())) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_PAYMENT_PROOF_DEADLINE_PASSED);
        }
        // The same checks as booking it: no payment goes to a car or an owner that stopped being bookable.
        bookingChecks.lockBookable(riderId, r.getCarId());
        final StoredFile file = storedFileService.create(riderId, originalFilename, contentType, data);
        // The status and the deadline are checked again on the locked row.
        final ReceiptAttachment attachment =
                reservationService.attachPaymentReceipt(reservationId, riderId, file.getId(), now);
        if (!attachment.isAttached()) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_PAYMENT_RECEIPT_CONFLICT);
        }
        attachment.getReplacedFileId().ifPresent(storedFileService::deleteById);
        LOGGER.atInfo().addArgument(riderId).addArgument(reservationId)
                .log("Rider riderId={} stored the payment receipt of reservation id={}");
        return attachment.isCreated();
    }

    @Override
    @Transactional
    public Reservation acceptWithPaymentReceipt(final long riderId, final long reservationId) {
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final Reservation pending = queryService.getRiderReservationById(riderId, reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND));
        // Locks the rider and the car before the reservation, the order every booking step takes.
        bookingChecks.lockBookable(riderId, pending.getCarId());
        final PaymentConfirmation outcome = reservationService.acceptWithPaymentReceipt(reservationId, riderId, now);
        switch (outcome) {
            case ACCEPTED -> {
                // Accepting reached the row, so it exists.
                final Reservation accepted = queryService.getRiderReservationById(riderId, reservationId)
                        .orElseThrow();
                mailComposer.sendOwnerPaymentProofReceived(reservationId, riderId, accepted);
                mailComposer.sendRiderReservationConfirmedAfterPaymentProof(riderId, accepted);
                LOGGER.atInfo().addArgument(riderId).addArgument(reservationId)
                        .log("Rider riderId={} confirmed the payment of reservation id={}");
                return accepted;
            }
            case NOT_FOUND -> throw new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND);
            case NOT_PENDING -> throw new ReservationConflictException(MessageKeys.RESERVATION_ACCEPT_NOT_PENDING);
            case RECEIPT_MISSING ->
                    throw new ReservationConflictException(MessageKeys.RESERVATION_PAYMENT_RECEIPT_REQUIRED);
            case DEADLINE_PASSED ->
                    throw new ReservationConflictException(MessageKeys.RESERVATION_PAYMENT_PROOF_DEADLINE_PASSED);
            default -> throw new IllegalStateException("Unhandled payment confirmation " + outcome);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredFile> findPaymentReceiptForParticipant(final long userId, final long reservationId) {
        final Optional<Reservation> resOpt = findReservationForParticipant(userId, reservationId);
        if (resOpt.isEmpty()) {
            return Optional.empty();
        }
        final Reservation r = resOpt.get();
        return r.getPaymentReceiptFileId()
                .flatMap(storedFileService::findById)
                .filter(sf -> sf.getUploaderUserId() == r.getRiderId());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BinaryContent> findPaymentReceiptContentForParticipant(
            final long userId, final long reservationId) {
        // Map to a detached value object inside this transaction so the controller doesn't
        // depend on the JPA entity (issue #16).
        return findPaymentReceiptForParticipant(userId, reservationId)
                .map(sf -> new BinaryContent(sf.getData(), sf.getContentType(), sf.getFileName()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BinaryContent> findPaymentReceiptContentForAdmin(final long reservationId) {
        return queryService.getReservationById(reservationId)
                .flatMap(Reservation::getPaymentReceiptFileId)
                .flatMap(storedFileService::findById)
                .map(sf -> new BinaryContent(sf.getData(), sf.getContentType(), sf.getFileName()));
    }

    // ---------------------------------------------------------------------------------------
    // Refund receipt upload and owner auto-unblock
    // ---------------------------------------------------------------------------------------

    @Override
    @Transactional
    public boolean attachRefundReceiptByOwner(
            final long ownerUserId,
            final long reservationId,
            final String originalFilename,
            final String contentType,
            final byte[] data) {
        validateReceiptUpload(originalFilename, contentType, data, MessageKeys.RESERVATION_REFUND_RECEIPT_INVALID,
                MessageKeys.RESERVATION_REFUND_RECEIPT_TOO_LARGE);
        // Before the file insert, which share-locks the owner: two uploads upgrading that lock would deadlock.
        userService.getUserByIdForUpdate(ownerUserId);
        final Reservation r = queryService.getOwnerReservationById(ownerUserId, reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(MessageKeys.RESERVATION_RIDER_LISTING_NOT_FOUND));
        if (r.getStatus() != Reservation.Status.CANCELLED_BY_OWNER
                && r.getStatus() != Reservation.Status.CANCELLED_BY_RIDER) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_REFUND_RECEIPT_CONFLICT);
        }
        if (!r.isPaymentRefundRequired()) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_REFUND_RECEIPT_CONFLICT);
        }
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final StoredFile file = storedFileService.create(ownerUserId, originalFilename, contentType, data);
        final ReceiptAttachment attachment =
                reservationService.attachRefundReceipt(reservationId, ownerUserId, file.getId(), now);
        if (!attachment.isAttached()) {
            throw new ReservationConflictException(MessageKeys.RESERVATION_REFUND_RECEIPT_CONFLICT);
        }
        attachment.getReplacedFileId().ifPresent(storedFileService::deleteById);
        // The upload only stores the receipt: the REFUND_OVERDUE block is lifted by the refund sweep.
        if (attachment.isCreated()) {
            final Reservation after = queryService.getOwnerReservationById(ownerUserId, reservationId).orElse(r);
            mailComposer.sendRiderRefundProofReceived(reservationId, after);
        }
        LOGGER.atInfo().addArgument(ownerUserId).addArgument(reservationId)
                .log("Owner ownerUserId={} stored the refund receipt of reservation id={}");
        return attachment.isCreated();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredFile> findRefundReceiptForParticipant(final long userId, final long reservationId) {
        final Optional<Reservation> resOpt = findReservationForParticipant(userId, reservationId);
        if (resOpt.isEmpty()) {
            return Optional.empty();
        }
        final Reservation r = resOpt.get();
        final Optional<Long> fileIdOpt = r.getPaymentRefundReceiptFileId();
        if (fileIdOpt.isEmpty()) {
            return Optional.empty();
        }
        final Optional<StoredFile> fileOpt = storedFileService.findById(fileIdOpt.get());
        if (fileOpt.isEmpty()) {
            return Optional.empty();
        }
        final Optional<User> ownerOpt = support.resolveOwnerFromReservation(r);
        if (ownerOpt.isEmpty() || fileOpt.get().getUploaderUserId() != ownerOpt.get().getId()) {
            return Optional.empty();
        }
        return fileOpt;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BinaryContent> findRefundReceiptContentForParticipant(
            final long userId, final long reservationId) {
        return findRefundReceiptForParticipant(userId, reservationId)
                .map(sf -> new BinaryContent(sf.getData(), sf.getContentType(), sf.getFileName()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BinaryContent> findRefundReceiptContentForAdmin(final long reservationId) {
        return queryService.getReservationById(reservationId)
                .flatMap(Reservation::getPaymentRefundReceiptFileId)
                .flatMap(storedFileService::findById)
                .map(sf -> new BinaryContent(sf.getData(), sf.getContentType(), sf.getFileName()));
    }

    private Optional<Reservation> findReservationForParticipant(final long userId, final long reservationId) {
        final Optional<Reservation> asRider = queryService.getRiderReservationById(userId, reservationId);
        return asRider.isPresent() ? asRider : queryService.getOwnerReservationById(userId, reservationId);
    }

    private void validateReceiptUpload(
            final String originalFilename,
            final String contentType,
            final byte[] data,
            final String invalidKey,
            final String tooLargeKey) {
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new RiderReservationException(invalidKey);
        }
        if (!StoredFile.isAllowedPaymentReceiptContentType(contentType)) {
            throw new RiderReservationException(invalidKey);
        }
        final int len = data == null ? 0 : data.length;
        if (len == 0) {
            throw new RiderReservationException(invalidKey);
        }
        if (!BinaryMagicBytes.matchesDeclared(contentType, data)) {
            throw new RiderReservationException(invalidKey);
        }
        if (len > paymentReceiptUploadPolicy.getMaxBytes()) {
            throw new RiderReservationException(tooLargeKey, paymentReceiptUploadPolicy.getMaxMegabytesRoundedUp());
        }
    }

    // ---------------------------------------------------------------------------------------
    // Reminder jobs
    // ---------------------------------------------------------------------------------------

    // Deliberately NOT @Transactional: each reminder is claimed in its own REQUIRES_NEW transaction and
    // the @Async email is sent only AFTER that claim commits, so a rolled-back batch cannot leave a
    // reminder marked-sent-but-not-delivered nor re-send a duplicate on the next run.
    @Override
    public int dispatchDuePaymentProofReminderEmails() {
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final List<Reservation> candidates = reservationService.findReservationsWithDuePendingPaymentProof(now);
        LOGGER.atInfo().addArgument(candidates.size()).log("Due payment proof reminder run: {} candidate reservation(s)");
        int queued = 0;
        for (final Reservation reservation : candidates) {
            final Optional<ReservationMailPayload> payload;
            final boolean claimed;
            try {
                payload = mailComposer.buildDuePaymentProofReminder(reservation);
                if (payload.isEmpty()) {
                    LOGGER.atWarn().addArgument(reservation.getId())
                            .log("Skipping due payment proof reminder: missing data (reservation id={})");
                    continue;
                }
                claimed = sweepRowProcessor.claimDuePaymentProofReminder(reservation.getId());
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(reservation.getId())
                        .log("Failed to claim due payment proof reminder (reservation id={})");
                continue;
            }
            if (!claimed) {
                continue;
            }
            try {
                mailComposer.sendDuePaymentProofReminder(payload.get());
                queued++;
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(reservation.getId())
                        .log("Failed to queue due payment proof reminder email (reservation id={})");
            }
        }
        LOGGER.atInfo().addArgument(queued).log("Due payment proof reminder run: queued {} email(s)");
        return queued;
    }

    // Deliberately NOT @Transactional: same per-row claim-then-mail-after-commit pattern as the
    // due-payment-proof reminder above.
    @Override
    public int dispatchDueRefundProofReminderEmails() {
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final List<Reservation> candidates = reservationService.findReservationsWithDuePendingRefundProof(now);
        LOGGER.atInfo().addArgument(candidates.size()).log("Due refund proof reminder run: {} candidate reservation(s)");
        int queued = 0;
        for (final Reservation reservation : candidates) {
            final boolean claimed;
            try {
                claimed = sweepRowProcessor.claimDueRefundProofReminder(reservation.getId());
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(reservation.getId())
                        .log("Failed to claim due refund proof reminder (reservation id={})");
                continue;
            }
            if (!claimed) {
                continue;
            }
            try {
                sendOwnerRefundProofObligationEmail(reservation, true);
                queued++;
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(reservation.getId())
                        .log("Failed to queue due refund proof reminder email (reservation id={})");
            }
        }
        LOGGER.atInfo().addArgument(queued).log("Due refund proof reminder run: queued {} email(s)");
        return queued;
    }

    /**
     * Deliberately NOT {@code @Transactional}: pure {@code @Async} mail dispatch (no DB writes).
     * Payload composition happens in the caller’s transaction when needed.
     */
    @Override
    public void sendOwnerRefundProofObligationEmail(final Reservation reservation, final boolean dueReminder) {
        mailComposer.sendOwnerRefundProofObligation(reservation, dueReminder);
    }

    // ---------------------------------------------------------------------------------------
    // Refund overdue sweep
    // ---------------------------------------------------------------------------------------

    // Deliberately NOT @Transactional: each owner is blocked in its own REQUIRES_NEW transaction and the
    // block email is sent only AFTER that commit, so a rolled-back batch never emails an owner who was not
    // actually blocked (which would re-block + re-email next run).
    @Override
    public int sweepRefundOverdueAndBlockOwners() {
        final OffsetDateTime now = OffsetDateTime.now(clock);
        final List<Reservation> overdue = reservationService.findReservationsWithOverdueRefundProof(now);
        LOGGER.atInfo().addArgument(overdue.size()).log("Refund-overdue sweep: {} reservation(s) with lapsed deadline");
        if (overdue.isEmpty()) {
            return 0;
        }
        // Group reservations by owner so we issue a single block + single email per owner.
        final Map<Long, List<Reservation>> byOwner = new LinkedHashMap<>();
        for (final Reservation r : overdue) {
            support.resolveOwnerFromReservation(r)
                    .ifPresent(o -> byOwner.computeIfAbsent(o.getId(), k -> new ArrayList<>()).add(r));
        }
        int blockedCount = 0;
        for (final Map.Entry<Long, List<Reservation>> entry : byOwner.entrySet()) {
            final long ownerId = entry.getKey();
            final Optional<User> blockedOwner;
            try {
                blockedOwner = sweepRowProcessor.blockOwnerForRefundOverdueIfEligible(ownerId);
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(ownerId)
                        .log("Failed to block ownerId={} during refund-overdue sweep");
                continue;
            }
            if (blockedOwner.isEmpty()) {
                continue;
            }
            blockedCount++;
            try {
                mailComposer.sendOwnerBlockedEmail(blockedOwner.get(), entry.getValue());
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(ownerId)
                        .log("Failed to send owner-blocked email (ownerId={})");
            }
        }
        LOGGER.atInfo().addArgument(blockedCount).log("Refund-overdue sweep: blocked {} owner(s)");
        return blockedCount;
    }

    // Deliberately NOT @Transactional: each owner is unblocked in its own REQUIRES_NEW transaction, so one
    // failing owner does not keep the others blocked.
    @Override
    public int unblockOwnersWithoutOverdueRefundProof() {
        final OffsetDateTime now = OffsetDateTime.now(clock);
        int unblocked = 0;
        for (final long ownerId : reservationService.findRefundOverdueBlockedOwnerIdsWithoutOverdueProof(now)) {
            try {
                if (sweepRowProcessor.unblockOwnerIfNoOverdueRefundProof(ownerId, now)) {
                    unblocked++;
                }
            } catch (final RuntimeException e) {
                LOGGER.atError().setCause(e).addArgument(ownerId)
                        .log("Failed to unblock ownerId={} during refund-overdue sweep");
            }
        }
        LOGGER.atInfo().addArgument(unblocked).log("Refund-overdue sweep: unblocked {} owner(s)");
        return unblocked;
    }
}
