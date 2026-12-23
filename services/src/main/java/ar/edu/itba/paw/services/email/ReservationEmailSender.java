package ar.edu.itba.paw.services.email;

import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.MessageSource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import ar.edu.itba.paw.exception.email.EmailMessagingException;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.util.rules.SupportedLocales;
import ar.edu.itba.paw.models.email.reservation.ReservationCancellationEmailPayload;
import ar.edu.itba.paw.models.email.reservation.chat.ReservationChatDigestConversationEntry;
import ar.edu.itba.paw.models.email.reservation.chat.ReservationChatDigestEmailPayload;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderCarReturnEmailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderRefundProofReceivedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderReviewInviteEmailPayload;
import ar.edu.itba.paw.mail.MailDispatchSupport;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;

/**
 * Mails about a reservation: its lifecycle, the return reminders, the review invitation and the chat digest.
 *
 * Every public method is an {@code @Async} mail sender (Thymeleaf render and dispatch through
 * {@link MailDispatchSupport}) that touches no JPA state, so none has {@code @Transactional}. Only
 * {@link EmailServiceImpl} uses this class: it waits for the commit.
 */
@Component
class ReservationEmailSender {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReservationEmailSender.class);

    private static final String CANCELLED_BY_ADMIN_INTRO = "mail.reservationCancelled.intro.byAdmin";
    private static final String RESERVATION_CONFIRMATION_USER_TEMPLATE = "html/reservation-confirmation-rider";
    private static final String RESERVATION_CONFIRMATION_OWNER_TEMPLATE = "html/reservation-confirmation-owner";
    private static final String RIDER_RESERVATION_CONFIRMED_AFTER_PROOF_TEMPLATE = "html/rider-reservation-confirmed-after-proof";
    private static final String RESERVATION_CANCELLATION_USER_TEMPLATE = "html/reservation-cancellation-rider";
    private static final String RESERVATION_CANCELLATION_OWNER_TEMPLATE = "html/reservation-cancellation-owner";
    private static final String RESERVATION_REMINDER_TEMPLATE = "html/reservation-reminder-rider";
    private static final String RIDER_RETURN_REMINDER_TEMPLATE = "html/rider-return-reminder";
    private static final String RIDER_RETURN_CHECKOUT_TEMPLATE = "html/rider-return-checkout";
    private static final String RIDER_REVIEW_INVITE_TEMPLATE = "html/rider-review-invite";
    private static final String RIDER_DUE_PAYMENT_PROOF_TEMPLATE = "html/reservation-due-payment-reminder-rider";
    private static final String RIDER_REFUND_PROOF_RECEIVED_TEMPLATE = "html/rider-refund-proof-received";
    private static final String RESERVATION_CHAT_DIGEST_TEMPLATE = "html/reservation-chat-digest";

    private final MailDispatchSupport mailDispatch;
    private final MailPublicUrls mailPublicUrls;
    private final MessageSource emailMessageSource;
    private final TemplateEngine htmlTemplateEngine;
    private final ReservationTimingPolicy reservationTimingPolicy;

    @Autowired
    ReservationEmailSender(
            final MailDispatchSupport mailDispatch,
            final MailPublicUrls mailPublicUrls,
            @Qualifier("emailMessageSource") final MessageSource emailMessageSource,
            @Qualifier("emailTemplateEngine") final TemplateEngine htmlTemplateEngine,
            final ReservationTimingPolicy reservationTimingPolicy) {
        this.mailDispatch = mailDispatch;
        this.mailPublicUrls = mailPublicUrls;
        this.emailMessageSource = emailMessageSource;
        this.htmlTemplateEngine = htmlTemplateEngine;
        this.reservationTimingPolicy = reservationTimingPolicy;
    }

    // -------- Shared reservation-context helpers (rider/owner reservation templates) --------

    private static boolean skipBecauseNullPayload(final Object payload, final String method) {
        if (payload != null) {
            return false;
        }
        LOGGER.atError().log("{} called with null payload", method);
        return true;
    }

    /** Shared reservation fields; CTA variables are added by the caller (templates differ). */
    private Context buildReservationNotificationContext(final ReservationMailPayload payload, final Locale mailLocale) {
        final Context ctx = new Context(mailLocale);
        mailDispatch.setHtmlLangFromLocale(ctx, mailLocale);
        ctx.setVariable("reservationTotal", payload.getReservationTotal());
        ctx.setVariable("riderFullName", payload.getRiderFullName());
        ctx.setVariable("vehicleLabel", payload.getVehicleLabel());
        ctx.setVariable("startDateFormatted", mailDispatch.formatWallDateTime(payload.getStartDate(), mailLocale));
        ctx.setVariable("endDateFormatted", mailDispatch.formatWallDateTime(payload.getEndDate(), mailLocale));
        setDeliveryLocation(ctx, payload.getDeliveryLocation());
        ctx.setVariable("ownerFullName", payload.getOwnerFullName());
        final Locale loc = mailLocale != null ? mailLocale : SupportedLocales.DEFAULT;
        ctx.setVariable("ownerEmail", mailDispatch.nonBlankEmailForDisplay(payload.getOwnerEmail(), loc));
        ctx.setVariable("ownerCbu", payload.getOwnerCbu() != null ? payload.getOwnerCbu() : "");
        return ctx;
    }

    private static void setDeliveryLocation(final Context ctx, final String delivery) {
        final boolean hasDelivery = delivery != null && !delivery.isBlank();
        ctx.setVariable("hasDeliveryLocation", hasDelivery);
        ctx.setVariable("deliveryLocation", hasDelivery ? delivery : "");
    }

    private Context buildReservationConfirmationMailContext(final ReservationMailPayload payload, final Locale mailLocale) {
        final Context ctx = buildReservationNotificationContext(payload, mailLocale);
        ctx.setVariable("ctaUrlRider", mailPublicUrls.absolutePathWithSelf(
                "/my-reservations/" + payload.getReservationId(), "reservations", payload.getReservationId()));
        ctx.setVariable("ctaUrlOwner", mailPublicUrls.absolutePathWithSelf(
                "/my-reservations/" + payload.getReservationId() + "?role=owner",
                "reservations",
                payload.getReservationId()));
        return ctx;
    }

    /** Rider-facing templates that deep-link into {@code GET /my-reservations/{id}}. */
    private Context buildRiderReservationDetailMailContext(final ReservationMailPayload payload, final Locale mailLocale) {
        final Context ctx = buildReservationNotificationContext(payload, mailLocale);
        ctx.setVariable("ctaUrl", mailPublicUrls.absolutePathWithSelf(
                "/my-reservations/" + payload.getReservationId(), "reservations", payload.getReservationId()));
        return ctx;
    }

    private Context buildReservationCancellationRiderMailContext(
            final ReservationMailPayload payload,
            final Locale mailLocale,
            final String introKey) {
        final Context ctx = buildRiderReservationDetailMailContext(payload, mailLocale);
        ctx.setVariable("cancellationIntroRider", emailMessageSource.getMessage(introKey, null, mailLocale));
        return ctx;
    }

    private Context buildReservationCancellationOwnerMailContext(
            final ReservationMailPayload payload,
            final Locale mailLocale,
            final String introKey) {
        final Context ctx = buildReservationNotificationContext(payload, mailLocale);
        // The owner reads her own address whole; only the rider waits for the payment receipt to see it.
        setDeliveryLocation(ctx, payload.getOwnerHandoverLocation());
        ctx.setVariable("ctaUrl", mailPublicUrls.absolutePathWithSelf(
                "/my-reservations/" + payload.getReservationId() + "?role=owner",
                "reservations",
                payload.getReservationId()));
        ctx.setVariable("cancellationIntroOwner", emailMessageSource.getMessage(introKey, null, mailLocale));
        return ctx;
    }

    private static String riderCancellationIntroKey(final ReservationCancellationEmailPayload payload) {
        return switch (payload.getCancellationStatus()) {
            case CANCELLED_BY_RIDER -> "mail.reservationCancelled.introRider.byRider";
            case CANCELLED_BY_OWNER -> "mail.reservationCancelled.introRider.byOwner";
            case CANCELLED_BY_ADMIN -> CANCELLED_BY_ADMIN_INTRO;
            case CANCELLED_DUE_TO_MISSING_PAYMENT_PROOF -> "mail.reservationCancelled.introRider.missingProof";
            default -> "mail.reservationCancelled.intro.generic";
        };
    }

    private static String ownerCancellationIntroKey(final ReservationCancellationEmailPayload payload) {
        return switch (payload.getCancellationStatus()) {
            case CANCELLED_BY_RIDER -> "mail.reservationCancelled.introOwner.byRider";
            case CANCELLED_BY_OWNER -> "mail.reservationCancelled.introOwner.byOwner";
            case CANCELLED_BY_ADMIN -> CANCELLED_BY_ADMIN_INTRO;
            case CANCELLED_DUE_TO_MISSING_PAYMENT_PROOF -> "mail.reservationCancelled.introOwner.missingProof";
            default -> "mail.reservationCancelled.intro.generic";
        };
    }

    private Context buildRiderCarReturnContext(final RiderCarReturnEmailPayload payload, final Locale mailLocale) {
        final Context ctx = new Context(mailLocale);
        mailDispatch.setHtmlLangFromLocale(ctx, mailLocale);
        ctx.setVariable("riderFullName", payload.getRiderFullName());
        ctx.setVariable("vehicleLabel", payload.getVehicleLabel());
        ctx.setVariable("ownerEmail", mailDispatch.nonBlankEmailForDisplay(payload.getOwnerEmail(), mailLocale));
        ctx.setVariable("checkoutFormatted", payload.getCheckoutFormatted());
        ctx.setVariable("returnLocationLine", payload.getReturnLocationLine());
        ctx.setVariable("ctaUrl", mailPublicUrls.absolutePath(payload.getReservationDetailPath()));
        return ctx;
    }

    // -------- Reservation lifecycle emails (rider+owner; remain owned by this service) --------

    @Async("mailTaskExecutor")
    public void sendReservationConfirmationEmail(final ReservationMailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendReservationConfirmationEmail")) {
            return;
        }
        sendReservationRequestEmails(payload, RequestMailKeys.CREATED);
    }

    @Async("mailTaskExecutor")
    public void sendReservationEditedEmail(final ReservationMailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendReservationEditedEmail")) {
            return;
        }
        sendReservationRequestEmails(payload, RequestMailKeys.EDITED);
    }

    /**
     * The message key prefixes of the request mails: the rider's ({@code emailTitle}, {@code introRider},
     * {@code subject}) and the owner's ({@code emailTitle}, {@code introOwner}, {@code subject}). Both share the
     * templates, which read the title and intro from the prefix.
     */
    private enum RequestMailKeys {
        CREATED("mail.reservationRequestSent", "mail.reservationRequestReceived"),
        EDITED("mail.reservationRequestEdited", "mail.reservationRequestEditedOwner");

        private final String rider;
        private final String owner;

        RequestMailKeys(final String rider, final String owner) {
            this.rider = rider;
            this.owner = owner;
        }
    }

    private void sendReservationRequestEmails(final ReservationMailPayload payload, final RequestMailKeys keys) {
        final Context riderCtx = buildReservationConfirmationMailContext(payload, payload.getMessageLocale());
        riderCtx.setVariable("requestMailKeys", keys.rider);
        final Context ownerCtx = buildReservationConfirmationMailContext(payload, payload.getOwnerMailLocale());
        ownerCtx.setVariable("requestMailKeys", keys.owner);
        setDeliveryLocation(ownerCtx, payload.getOwnerHandoverLocation());
        try {
            sendReservationConfirmationToClient(payload, riderCtx, keys.rider + ".subject");
            sendReservationConfirmationToOwner(payload, ownerCtx, keys.owner + ".subject");
            LOGGER.atInfo().addArgument(keys).addArgument(payload.getReservationId())
                    .log("Reservation request emails ({}) sent to the rider and the owner (reservation id={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(keys).addArgument(payload.getReservationId())
                    .log("Failed to send reservation request email ({}) (reservation id={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendRiderReservationConfirmedAfterPaymentProof(final ReservationMailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendRiderReservationConfirmedAfterPaymentProof")) {
            return;
        }
        final Context ctx = buildReservationConfirmationMailContext(payload, payload.getMessageLocale());
        try {
            mailDispatch.runMail(() -> {
                final String htmlContent = htmlTemplateEngine.process(RIDER_RESERVATION_CONFIRMED_AFTER_PROOF_TEMPLATE, ctx);
                final String subject = emailMessageSource.getMessage(
                        "mail.reservationConfirmedAfterProof.subject",
                        new Object[] { payload.getVehicleLabel() },
                        payload.getMessageLocale());
                mailDispatch.sendEmail(payload.getRecipientEmail(), subject, htmlContent);
            });
            LOGGER.atInfo().addArgument(payload.getReservationId())
                    .log("Rider reservation confirmed-after-proof email sent (reservation id={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(payload.getReservationId())
                    .log("Failed to send rider confirmed-after-proof email (reservation id={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendReservationReminderEmail(final ReservationMailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendReservationReminderEmail")) {
            return;
        }
        final Locale mailLocale = payload.getMessageLocale();
        final Context ctx = buildRiderReservationDetailMailContext(payload, mailLocale);
        final String to = payload.getRecipientEmail();
        try {
            mailDispatch.runMail(() -> {
                final String htmlContent = htmlTemplateEngine.process(RESERVATION_REMINDER_TEMPLATE, ctx);
                final String subject = emailMessageSource.getMessage("mail.reservationReminder.subject", null, mailLocale);
                mailDispatch.sendEmail(to, subject, htmlContent);
            });
            LOGGER.atInfo().addArgument(payload.getReservationId())
                    .log("Reservation reminder email sent (reservation id={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(payload.getReservationId())
                    .log("Failed to send reservation reminder email (reservation id={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendRiderDuePaymentProofEmail(final ReservationMailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendRiderDuePaymentProofEmail")) {
            return;
        }
        final Locale mailLocale = payload.getMessageLocale();
        final Context ctx = buildReservationConfirmationMailContext(payload, mailLocale);
        ctx.setVariable("duePaymentReminderHours", reservationTimingPolicy.getPaymentProofReminderLeadHours());
        final String to = payload.getRecipientEmail();
        try {
            mailDispatch.runMail(() -> {
                final String htmlContent = htmlTemplateEngine.process(RIDER_DUE_PAYMENT_PROOF_TEMPLATE, ctx);
                final String subject = emailMessageSource.getMessage(
                        "mail.reservationDuePaymentProof.subject",
                        new Object[] { payload.getVehicleLabel() },
                        mailLocale);
                mailDispatch.sendEmail(to, subject, htmlContent);
            });
            LOGGER.atInfo().addArgument(payload.getReservationId())
                    .log("Due payment proof reminder email queued (reservation id={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(payload.getReservationId())
                    .log("Failed to queue due payment proof reminder email (reservation id={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendReservationCancellationEmail(final ReservationCancellationEmailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendReservationCancellationEmail")) {
            return;
        }
        final ReservationMailPayload mail = payload.getMail();
        if (skipBecauseNullPayload(mail, "sendReservationCancellationEmail")) {
            return;
        }
        final Context riderCtx = buildReservationCancellationRiderMailContext(
                mail, mail.getMessageLocale(), riderCancellationIntroKey(payload));

        try {
            sendReservationCancellationToClient(mail, riderCtx, mail.getRecipientEmail());
            if (!payload.isNotifyOwnerCancellation()) {
                // The owner learns of the cancellation from the refund obligation mail instead.
                LOGGER.atInfo().addArgument(mail.getReservationId())
                        .log("Reservation cancellation email sent to the rider (reservation id={})");
                return;
            }
            sendReservationCancellationToOwner(mail, buildReservationCancellationOwnerMailContext(
                    mail, mail.getOwnerMailLocale(), ownerCancellationIntroKey(payload)));
            LOGGER.atInfo().addArgument(mail.getReservationId())
                    .log("Reservation cancellation emails sent to the rider and the owner (reservation id={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(mail.getReservationId())
                    .log("Failed to send reservation cancellation email (reservation id={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendRiderReturnReminderEmail(final RiderCarReturnEmailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendRiderReturnReminderEmail")) {
            return;
        }
        final Locale mailLocale = payload.getMessageLocale();
        final Context ctx = buildRiderCarReturnContext(payload, mailLocale);
        final String to = payload.getRecipientEmail();
        try {
            mailDispatch.runMail(() -> {
                final String htmlContent = htmlTemplateEngine.process(RIDER_RETURN_REMINDER_TEMPLATE, ctx);
                final String subject = emailMessageSource.getMessage("mail.riderReturnReminder.subject", null, mailLocale);
                mailDispatch.sendEmail(to, subject, htmlContent);
            });
            LOGGER.atInfo().addArgument(payload.getReservationDetailPath())
                    .log("Return reminder email queued (reservation path={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(payload.getReservationDetailPath())
                    .log("Failed to queue return reminder email (reservation path={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendRiderReturnCheckoutEmail(final RiderCarReturnEmailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendRiderReturnCheckoutEmail")) {
            return;
        }
        final Locale mailLocale = payload.getMessageLocale();
        final Context ctx = buildRiderCarReturnContext(payload, mailLocale);
        final String to = payload.getRecipientEmail();
        try {
            mailDispatch.runMail(() -> {
                final String htmlContent = htmlTemplateEngine.process(RIDER_RETURN_CHECKOUT_TEMPLATE, ctx);
                final String subject = emailMessageSource.getMessage("mail.riderReturnCheckout.subject", null, mailLocale);
                mailDispatch.sendEmail(to, subject, htmlContent);
            });
            LOGGER.atInfo().addArgument(payload.getReservationDetailPath())
                    .log("Return checkout email queued (reservation path={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(payload.getReservationDetailPath())
                    .log("Failed to queue return checkout email (reservation path={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendRiderReviewInviteEmail(final RiderReviewInviteEmailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendRiderReviewInviteEmail")) {
            return;
        }
        final Locale mailLocale = payload.getMessageLocale();
        final Context ctx = new Context(mailLocale);
        mailDispatch.setHtmlLangFromLocale(ctx, mailLocale);
        ctx.setVariable("riderFullName", payload.getRiderFullName());
        ctx.setVariable("vehicleLabel", payload.getVehicleLabel());
        ctx.setVariable("ctaUrl", mailPublicUrls.absolutePath(payload.getReviewSectionPath()));
        final String to = payload.getRecipientEmail();
        try {
            mailDispatch.runMail(() -> {
                final String htmlContent = htmlTemplateEngine.process(RIDER_REVIEW_INVITE_TEMPLATE, ctx);
                final String subject = emailMessageSource.getMessage("mail.riderReviewInvite.subject", null, mailLocale);
                mailDispatch.sendEmail(to, subject, htmlContent);
            });
            LOGGER.atInfo().addArgument(payload.getReviewSectionPath())
                    .log("Rider review invite email queued (reservation path={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(payload.getReviewSectionPath())
                    .log("Failed to queue rider review invite email (reservation path={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendRiderRefundProofReceivedEmail(final RiderRefundProofReceivedEmailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendRiderRefundProofReceivedEmail")) {
            return;
        }
        final Locale mailLocale = payload.getMessageLocale();
        final Context ctx = new Context(mailLocale);
        mailDispatch.setHtmlLangFromLocale(ctx, mailLocale);
        ctx.setVariable("riderFullName", payload.getRiderFullName());
        ctx.setVariable("ownerFullName", payload.getOwnerFullName());
        ctx.setVariable("ownerEmail", mailDispatch.nonBlankEmailForDisplay(payload.getOwnerEmail(), mailLocale));
        ctx.setVariable("vehicleLabel", payload.getVehicleLabel());
        ctx.setVariable("reservationTotal", payload.getReservationTotal());
        ctx.setVariable("startDateFormatted", mailDispatch.formatWallDateTime(payload.getStartDate(), mailLocale));
        ctx.setVariable("endDateFormatted", mailDispatch.formatWallDateTime(payload.getEndDate(), mailLocale));
        ctx.setVariable("ctaUrl",
                mailPublicUrls.absolutePathWithSelf(
                        "/my-reservations/" + payload.getReservationId(),
                        "reservations",
                        payload.getReservationId()));
        final String to = payload.getRecipientEmail();
        try {
            mailDispatch.runMail(() -> {
                final String htmlContent = htmlTemplateEngine.process(RIDER_REFUND_PROOF_RECEIVED_TEMPLATE, ctx);
                final String subject = emailMessageSource.getMessage(
                        "mail.riderRefundProofReceived.subject",
                        new Object[] { payload.getVehicleLabel() }, mailLocale);
                mailDispatch.sendEmail(to, subject, htmlContent);
            });
            LOGGER.atInfo().addArgument(payload.getReservationId())
                    .log("Rider refund-proof email queued (reservation id={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(payload.getReservationId())
                    .log("Failed to queue rider refund-proof email (reservation id={})");
        }
    }

    @Async("mailTaskExecutor")
    public void sendReservationChatDigestEmail(final ReservationChatDigestEmailPayload payload) {
        if (skipBecauseNullPayload(payload, "sendReservationChatDigestEmail")) {
            return;
        }
        final String to = payload.getRecipientEmail();
        if (to == null || to.isBlank()) {
            LOGGER.atError().log("sendReservationChatDigestEmail: missing recipient email");
            return;
        }
        if (payload.getConversations().isEmpty()) {
            return;
        }
        final Locale mailLocale = payload.getMessageLocale();
        final Context ctx = new Context(mailLocale);
        mailDispatch.setHtmlLangFromLocale(ctx, mailLocale);
        ctx.setVariable("recipientFullName", payload.getRecipientFullName());
        ctx.setVariable("totalMessageCount", payload.getTotalMessageCount());
        ctx.setVariable("conversationCount", payload.getConversations().size());
        ctx.setVariable("conversations", payload.getConversations());
        final List<Long> reservationIds = payload.getConversations().stream()
                .map(ReservationChatDigestConversationEntry::getReservationId)
                .toList();
        try {
            mailDispatch.runMail(() -> {
                final String htmlContent = htmlTemplateEngine.process(RESERVATION_CHAT_DIGEST_TEMPLATE, ctx);
                final String subject = emailMessageSource.getMessage(
                        "mail.reservationChatDigest.subject",
                        new Object[] { payload.getTotalMessageCount() }, mailLocale);
                mailDispatch.sendEmail(to, subject, htmlContent);
            });
            LOGGER.atInfo().addArgument(payload.getTotalMessageCount()).addArgument(reservationIds)
                    .log("Reservation chat digest email sent ({} message(s), reservation ids={})");
        } catch (final EmailMessagingException | RuntimeException e) {
            LOGGER.atError().setCause(e).addArgument(reservationIds)
                    .log("Failed to send reservation chat digest email (reservation ids={})");
        }
    }

    // -------- Reservation send helpers --------

    private void sendReservationConfirmationToClient(
            final ReservationMailPayload payload, final Context ctx, final String subjectKey)
            throws EmailMessagingException {
        mailDispatch.runMail(() -> {
            final String htmlContent = htmlTemplateEngine.process(RESERVATION_CONFIRMATION_USER_TEMPLATE, ctx);
            final String subject = emailMessageSource.getMessage(
                    subjectKey,
                    new Object[] { payload.getVehicleLabel() },
                    payload.getMessageLocale());
            mailDispatch.sendEmail(payload.getRecipientEmail(), subject, htmlContent);
        });
    }

    private void sendReservationConfirmationToOwner(
            final ReservationMailPayload payload, final Context ctx, final String subjectKey)
            throws EmailMessagingException {
        mailDispatch.runMail(() -> {
            ctx.setVariable("riderEmail",
                    mailDispatch.nonBlankEmailForDisplay(payload.getRecipientEmail(), payload.getOwnerMailLocale()));
            final String htmlContent = htmlTemplateEngine.process(RESERVATION_CONFIRMATION_OWNER_TEMPLATE, ctx);
            final String subject = emailMessageSource.getMessage(
                    subjectKey,
                    new Object[] { payload.getVehicleLabel() },
                    payload.getOwnerMailLocale());
            mailDispatch.sendEmail(payload.getOwnerEmail(), subject, htmlContent);
        });
    }

    private void sendReservationCancellationToClient(final ReservationMailPayload payload, final Context ctx,
                                                     final String to) throws EmailMessagingException {
        mailDispatch.runMail(() -> {
            final String htmlContent = htmlTemplateEngine.process(RESERVATION_CANCELLATION_USER_TEMPLATE, ctx);
            final String subject = emailMessageSource.getMessage(
                    "mail.reservationCancelled.subject",
                    new Object[] { payload.getVehicleLabel() },
                    payload.getMessageLocale());
            mailDispatch.sendEmail(to, subject, htmlContent);
        });
    }

    private void sendReservationCancellationToOwner(final ReservationMailPayload payload, final Context ctx)
            throws EmailMessagingException {
        mailDispatch.runMail(() -> {
            ctx.setVariable("riderEmail",
                    mailDispatch.nonBlankEmailForDisplay(payload.getRecipientEmail(), payload.getOwnerMailLocale()));
            final String htmlContent = htmlTemplateEngine.process(RESERVATION_CANCELLATION_OWNER_TEMPLATE, ctx);
            final String subject = emailMessageSource.getMessage(
                    "mail.reservationCancelled.subject",
                    new Object[] { payload.getVehicleLabel() },
                    payload.getOwnerMailLocale());
            mailDispatch.sendEmail(payload.getOwnerEmail(), subject, htmlContent);
        });
    }
}
