package ar.edu.itba.paw.services.support;

import java.util.ArrayList;
import java.util.List;
import ar.edu.itba.paw.models.email.admin.AdminInvitationEmailPayload;
import ar.edu.itba.paw.models.email.admin.AdminPromotedEmailPayload;
import ar.edu.itba.paw.models.email.user.EmailVerificationCodeEmailPayload;
import ar.edu.itba.paw.models.email.user.PasswordResetCodeEmailPayload;
import ar.edu.itba.paw.models.email.reservation.ReservationCancellationEmailPayload;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderCarReturnEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerPaymentProofReceivedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerRefundProofObligationEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerBlockedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderRefundProofReceivedEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarPausedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarPausedMissingCbuOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarPausedMissingIdentityOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarRejectedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.email.listing.CarValidatedByAdminOwnerEmailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderReviewInviteEmailPayload;
import ar.edu.itba.paw.models.email.reservation.chat.ReservationChatDigestEmailPayload;

import ar.edu.itba.paw.services.email.EmailService;

/**
 * State-based fake for {@link EmailService}: keeps the codes, the reservation requests, and the car pauses,
 * rejections and approvals it mailed, so a test can tell what the user received from what the DAO stored. Every other mail is discarded.
 */
public final class RecordingEmailService implements EmailService {

    private final List<String> mailedVerificationCodes = new ArrayList<>();
    private final List<String> mailedResetCodes = new ArrayList<>();
    private final List<ReservationMailPayload> mailedReservationRequests = new ArrayList<>();
    private final List<ReservationCancellationEmailPayload> mailedCancellations = new ArrayList<>();
    private final List<CarRejectedByAdminOwnerEmailPayload> mailedCarRejections = new ArrayList<>();

    private final List<CarValidatedByAdminOwnerEmailPayload> mailedCarApprovals = new ArrayList<>();

    private final List<CarPausedByAdminOwnerEmailPayload> mailedCarPauses = new ArrayList<>();

    private RecordingEmailService() {
    }

    public static RecordingEmailService create() {
        return new RecordingEmailService();
    }

    public List<String> mailedVerificationCodes() {
        return mailedVerificationCodes;
    }

    public List<String> mailedResetCodes() {
        return mailedResetCodes;
    }

    /** The payloads of the new and changed reservation request mails, in order. */
    public List<ReservationMailPayload> mailedReservationRequests() {
        return mailedReservationRequests;
    }

    public List<ReservationCancellationEmailPayload> mailedCancellations() {
        return mailedCancellations;
    }

    public List<CarRejectedByAdminOwnerEmailPayload> mailedCarRejections() {
        return mailedCarRejections;
    }

    public List<CarValidatedByAdminOwnerEmailPayload> mailedCarApprovals() {
        return mailedCarApprovals;
    }

    public List<CarPausedByAdminOwnerEmailPayload> mailedCarPauses() {
        return mailedCarPauses;
    }

    @Override
    public void sendReservationConfirmationEmail(final ReservationMailPayload payload) {
        mailedReservationRequests.add(payload);
    }

    @Override
    public void sendReservationEditedEmail(final ReservationMailPayload payload) {
        mailedReservationRequests.add(payload);
    }

    @Override
    public void sendRiderReservationConfirmedAfterPaymentProof(final ReservationMailPayload payload) {
    }

    @Override
    public void sendReservationCancellationEmail(final ReservationCancellationEmailPayload payload) {
        mailedCancellations.add(payload);
    }

    @Override
    public void sendEmailVerificationCode(final EmailVerificationCodeEmailPayload payload) {
        mailedVerificationCodes.add(payload.getCode());
    }

    @Override
    public void sendAdminInvitation(final AdminInvitationEmailPayload payload) {
    }

    @Override
    public void sendAdminPromoted(final AdminPromotedEmailPayload payload) {
    }

    @Override
    public void sendPasswordResetCode(final PasswordResetCodeEmailPayload payload) {
        mailedResetCodes.add(payload.getCode());
    }

    @Override
    public void sendReservationReminderEmail(final ReservationMailPayload payload) {
    }

    @Override
    public void sendRiderReturnReminderEmail(final RiderCarReturnEmailPayload payload) {
    }

    @Override
    public void sendRiderReturnCheckoutEmail(final RiderCarReturnEmailPayload payload) {
    }

    @Override
    public void sendRiderReviewInviteEmail(final RiderReviewInviteEmailPayload payload) {
    }

    @Override
    public void sendOwnerPaymentProofReceivedEmail(final OwnerPaymentProofReceivedEmailPayload payload) {
    }

    @Override
    public void sendRiderDuePaymentProofEmail(final ReservationMailPayload payload) {
    }

    @Override
    public void sendOwnerRefundProofObligationEmail(final OwnerRefundProofObligationEmailPayload payload) {
    }

    @Override
    public void sendOwnerBlockedEmail(final OwnerBlockedEmailPayload payload) {
    }

    @Override
    public void sendRiderRefundProofReceivedEmail(final RiderRefundProofReceivedEmailPayload payload) {
    }

    @Override
    public void sendListingPausedDueToMissingCbu(final CarPausedMissingCbuOwnerEmailPayload payload) {
    }

    @Override
    public void sendListingPausedDueToMissingIdentity(final CarPausedMissingIdentityOwnerEmailPayload payload) {
    }

    @Override
    public void sendCarPausedByAdmin(final CarPausedByAdminOwnerEmailPayload payload) {
        mailedCarPauses.add(payload);
    }

    @Override
    public void sendCarRejectedByAdmin(final CarRejectedByAdminOwnerEmailPayload payload) {
        mailedCarRejections.add(payload);
    }

    @Override
    public void sendCarValidatedByAdmin(final CarValidatedByAdminOwnerEmailPayload payload) {
        mailedCarApprovals.add(payload);
    }

    @Override
    public void sendReservationChatDigestEmail(final ReservationChatDigestEmailPayload payload) {
    }
}
