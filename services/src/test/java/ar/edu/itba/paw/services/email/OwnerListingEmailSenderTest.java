package ar.edu.itba.paw.services.email;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

import javax.mail.MessagingException;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMultipart;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mail.javamail.JavaMailSender;
import org.mockito.Mockito;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.templateresolver.DefaultTemplateResolver;

import ar.edu.itba.paw.mail.MailDispatchSupport;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.models.email.reservation.OwnerBlockedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerPaymentProofReceivedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerRefundProofObligationEmailPayload;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.support.RejectingJavaMailSender;

class OwnerListingEmailSenderTest {

    // The SPA highlights the owner's menu for a reservation detail opened with role=owner.
    private static final String OWNER_RESERVATION_41_URL =
            "http://localhost:8080/paw-2026a-08/my-reservations/41?role=owner&self=%2Freservations%2F41";

    private static final String OWNER_RESERVATIONS_URL =
            "http://localhost:8080/paw-2026a-08/my-cars/reservations";

    @BeforeEach
    void setUp() {
        RecordingLogProvider.clear();
    }

    @Test
    void testSendOwnerBlockedEmailLogsTheReservationsAndNotTheAddress() {
        // 1.Arrange
        final OwnerListingEmailSender service = serviceSendingWith(new RecordingJavaMailSender());

        // 2.Act
        service.sendOwnerBlockedEmail(blockedPayload());

        // 3.Assert
        Assertions.assertEquals(
                List.of("INFO Owner-blocked email queued (overdue refund proof reservation ids=[41, 42])"),
                RecordingLogProvider.entries());
    }

    @Test
    void testSendOwnerBlockedEmailLinksTheOwnerToTheirReservations() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final OwnerListingEmailSender service = serviceRenderingTheLinkWith(sender);

        // 2.Act
        service.sendOwnerBlockedEmail(blockedPayload());

        // 3.Assert
        Assertions.assertEquals(OWNER_RESERVATIONS_URL, onlyHtmlSent(sender));
    }

    @Test
    void testSendOwnerBlockedEmailGoesToTheOwner() throws MessagingException {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final OwnerListingEmailSender service = serviceSendingWith(sender);

        // 2.Act
        service.sendOwnerBlockedEmail(blockedPayload());

        // 3.Assert
        Assertions.assertEquals(1, sender.sent().size());
        Assertions.assertArrayEquals(
                InternetAddress.parse("owner@test.com"), sender.sent().get(0).getAllRecipients());
    }

    @Test
    void testSendOwnerBlockedEmailRejectedBySmtpLogsTheReservationsAndNotTheAddress() {
        // 1.Arrange
        final OwnerListingEmailSender service = serviceSendingWith(new RejectingJavaMailSender());

        // 2.Act
        service.sendOwnerBlockedEmail(blockedPayload());

        // 3.Assert
        final String log = String.join("\n", RecordingLogProvider.entries());
        Assertions.assertTrue(log.startsWith(
                "ERROR Failed to queue owner-blocked email (overdue refund proof reservation ids=[41, 42])"), log);
        Assertions.assertFalse(log.contains("owner@test.com"), log);
    }

    @Test
    void testPaymentProofReceivedEmailLinksTheReservationAsItsOwner() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final OwnerListingEmailSender service = serviceRenderingTheLinkWith(sender);

        // 2.Act
        service.sendOwnerPaymentProofReceivedEmail(OwnerPaymentProofReceivedEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("owner@test.com")
                .ownerFullName("Owner Name")
                .riderFullName("Rider Name")
                .vehicleLabel("brand model")
                .reservationTotal("100.00")
                .reservationId(41L)
                .startDate(OffsetDateTime.parse("2026-05-01T10:00:00Z"))
                .endDate(OffsetDateTime.parse("2026-05-03T18:00:00Z"))
                .build());

        // 3.Assert
        Assertions.assertEquals(OWNER_RESERVATION_41_URL, onlyHtmlSent(sender));
    }

    @Test
    void testRefundProofObligationEmailLinksTheReservationAsItsOwner() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final OwnerListingEmailSender service = serviceRenderingTheLinkWith(sender);

        // 2.Act
        service.sendOwnerRefundProofObligationEmail(OwnerRefundProofObligationEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("owner@test.com")
                .ownerFullName("Owner Name")
                .vehicleLabel("brand model")
                .reservationTotal("100.00")
                .reservationId(41L)
                .startDate(OffsetDateTime.parse("2026-05-01T10:00:00Z"))
                .endDate(OffsetDateTime.parse("2026-05-03T18:00:00Z"))
                .refundProofDeadlineAt(OffsetDateTime.parse("2026-05-06T18:00:00Z"))
                .build());

        // 3.Assert
        Assertions.assertEquals(OWNER_RESERVATION_41_URL, onlyHtmlSent(sender));
    }

    /** Renders every template as the bare {@code ctaUrl}, so a test reads the link the mail carries. */
    private static OwnerListingEmailSender serviceRenderingTheLinkWith(final JavaMailSender sender) {
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        final DefaultTemplateResolver linkOnly = new DefaultTemplateResolver();
        linkOnly.setTemplate("[(${ctaUrl})]");
        final TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(linkOnly);
        return new OwnerListingEmailSender(
                new MailDispatchSupport(new StandardEnvironment(), sender, messages, urls),
                urls, messages, engine, Mockito.mock(ReservationTimingPolicy.class));
    }

    private static String onlyHtmlSent(final RecordingJavaMailSender sender) {
        Assertions.assertEquals(1, sender.sent().size());
        try {
            return (String) ((MimeMultipart) sender.sent().get(0).getContent()).getBodyPart(0).getContent();
        } catch (final MessagingException | IOException e) {
            throw new AssertionError(e);
        }
    }

    private static OwnerListingEmailSender serviceSendingWith(final JavaMailSender sender) {
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        return new OwnerListingEmailSender(
                new MailDispatchSupport(new StandardEnvironment(), sender, messages, urls),
                urls, messages, new TemplateEngine(), null);
    }

    private static OwnerBlockedEmailPayload blockedPayload() {
        final OffsetDateTime deadline = OffsetDateTime.parse("2026-05-03T18:00:00Z");
        return OwnerBlockedEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("owner@test.com")
                .ownerFullName("Owner Name")
                .overdueReservations(List.of(
                        new OwnerBlockedEmailPayload.OverdueRefundReservation(41L, "brand model", deadline, "100.00"),
                        new OwnerBlockedEmailPayload.OverdueRefundReservation(42L, "brand model", deadline, "200.00")))
                .build();
    }
}
