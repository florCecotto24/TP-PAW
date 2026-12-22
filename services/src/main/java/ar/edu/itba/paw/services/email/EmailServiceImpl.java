package ar.edu.itba.paw.services.email;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ar.edu.itba.paw.models.email.admin.AdminInvitationEmailPayload;
import ar.edu.itba.paw.models.email.admin.AdminPromotedEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarPausedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarPausedMissingCbuOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarPausedMissingIdentityOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarRejectedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarValidatedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerBlockedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerPaymentProofReceivedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerRefundProofObligationEmailPayload;
import ar.edu.itba.paw.models.email.reservation.ReservationCancellationEmailPayload;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderCarReturnEmailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderRefundProofReceivedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderReviewInviteEmailPayload;
import ar.edu.itba.paw.models.email.reservation.chat.ReservationChatDigestEmailPayload;
import ar.edu.itba.paw.models.email.user.EmailVerificationCodeEmailPayload;
import ar.edu.itba.paw.models.email.user.PasswordResetCodeEmailPayload;

/**
 * The only way to send a mail: the {@code *EmailSender} classes render and send each group of them, and this one
 * waits for the {@link TransactionSynchronization#afterCommit() commit} when the caller has a transaction open, so a
 * write that rolls back never leaves a mail already sent. Without a transaction (the scheduled jobs that claim a row
 * and then send) the mail goes at once.
 *
 * The senders are {@code @Async}: waiting for the commit decides when the mail is handed over, not its thread. No
 * method here touches the database, so none has {@code @Transactional}.
 */
@Service
public class EmailServiceImpl implements EmailService {

    private final ReservationEmailSender reservationEmails;
    private final OwnerListingEmailSender ownerListingEmails;
    private final UserAccountEmailSender userAccountEmails;

    @Autowired
    EmailServiceImpl(
            final ReservationEmailSender reservationEmails,
            final OwnerListingEmailSender ownerListingEmails,
            final UserAccountEmailSender userAccountEmails) {
        this.reservationEmails = reservationEmails;
        this.ownerListingEmails = ownerListingEmails;
        this.userAccountEmails = userAccountEmails;
    }

    private void dispatch(final Runnable send) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    @Override
    public void sendReservationConfirmationEmail(final ReservationMailPayload payload) {
        dispatch(() -> reservationEmails.sendReservationConfirmationEmail(payload));
    }

    @Override
    public void sendReservationEditedEmail(final ReservationMailPayload payload) {
        dispatch(() -> reservationEmails.sendReservationEditedEmail(payload));
    }

    @Override
    public void sendRiderReservationConfirmedAfterPaymentProof(final ReservationMailPayload payload) {
        dispatch(() -> reservationEmails.sendRiderReservationConfirmedAfterPaymentProof(payload));
    }

    @Override
    public void sendReservationCancellationEmail(final ReservationCancellationEmailPayload payload) {
        dispatch(() -> reservationEmails.sendReservationCancellationEmail(payload));
    }

    @Override
    public void sendEmailVerificationCode(final EmailVerificationCodeEmailPayload payload) {
        dispatch(() -> userAccountEmails.sendEmailVerificationCode(payload));
    }

    @Override
    public void sendAdminInvitation(final AdminInvitationEmailPayload payload) {
        dispatch(() -> userAccountEmails.sendAdminInvitation(payload));
    }

    @Override
    public void sendAdminPromoted(final AdminPromotedEmailPayload payload) {
        dispatch(() -> userAccountEmails.sendAdminPromoted(payload));
    }

    @Override
    public void sendPasswordResetCode(final PasswordResetCodeEmailPayload payload) {
        dispatch(() -> userAccountEmails.sendPasswordResetCode(payload));
    }

    @Override
    public void sendReservationReminderEmail(final ReservationMailPayload payload) {
        dispatch(() -> reservationEmails.sendReservationReminderEmail(payload));
    }

    @Override
    public void sendRiderReturnReminderEmail(final RiderCarReturnEmailPayload payload) {
        dispatch(() -> reservationEmails.sendRiderReturnReminderEmail(payload));
    }

    @Override
    public void sendRiderReturnCheckoutEmail(final RiderCarReturnEmailPayload payload) {
        dispatch(() -> reservationEmails.sendRiderReturnCheckoutEmail(payload));
    }

    @Override
    public void sendRiderReviewInviteEmail(final RiderReviewInviteEmailPayload payload) {
        dispatch(() -> reservationEmails.sendRiderReviewInviteEmail(payload));
    }

    @Override
    public void sendOwnerPaymentProofReceivedEmail(final OwnerPaymentProofReceivedEmailPayload payload) {
        dispatch(() -> ownerListingEmails.sendOwnerPaymentProofReceivedEmail(payload));
    }

    @Override
    public void sendRiderDuePaymentProofEmail(final ReservationMailPayload payload) {
        dispatch(() -> reservationEmails.sendRiderDuePaymentProofEmail(payload));
    }

    @Override
    public void sendOwnerRefundProofObligationEmail(final OwnerRefundProofObligationEmailPayload payload) {
        dispatch(() -> ownerListingEmails.sendOwnerRefundProofObligationEmail(payload));
    }

    @Override
    public void sendOwnerBlockedEmail(final OwnerBlockedEmailPayload payload) {
        dispatch(() -> ownerListingEmails.sendOwnerBlockedEmail(payload));
    }

    @Override
    public void sendRiderRefundProofReceivedEmail(final RiderRefundProofReceivedEmailPayload payload) {
        dispatch(() -> reservationEmails.sendRiderRefundProofReceivedEmail(payload));
    }

    @Override
    public void sendListingPausedDueToMissingCbu(final CarPausedMissingCbuOwnerEmailPayload payload) {
        dispatch(() -> ownerListingEmails.sendListingPausedDueToMissingCbu(payload));
    }

    @Override
    public void sendListingPausedDueToMissingIdentity(final CarPausedMissingIdentityOwnerEmailPayload payload) {
        dispatch(() -> ownerListingEmails.sendListingPausedDueToMissingIdentity(payload));
    }

    @Override
    public void sendCarPausedByAdmin(final CarPausedByAdminOwnerEmailPayload payload) {
        dispatch(() -> ownerListingEmails.sendCarPausedByAdmin(payload));
    }

    @Override
    public void sendCarRejectedByAdmin(final CarRejectedByAdminOwnerEmailPayload payload) {
        dispatch(() -> ownerListingEmails.sendCarRejectedByAdmin(payload));
    }

    @Override
    public void sendCarValidatedByAdmin(final CarValidatedByAdminOwnerEmailPayload payload) {
        dispatch(() -> ownerListingEmails.sendCarValidatedByAdmin(payload));
    }

    @Override
    public void sendReservationChatDigestEmail(final ReservationChatDigestEmailPayload payload) {
        dispatch(() -> reservationEmails.sendReservationChatDigestEmail(payload));
    }
}
