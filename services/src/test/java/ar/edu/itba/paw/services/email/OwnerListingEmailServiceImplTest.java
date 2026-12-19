package ar.edu.itba.paw.services.email;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.TemplateEngine;

import ar.edu.itba.paw.mail.MailDispatchSupport;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.models.email.reservation.OwnerBlockedEmailPayload;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.support.RejectingJavaMailSender;

class OwnerListingEmailServiceImplTest {

    @BeforeEach
    void setUp() {
        RecordingLogProvider.clear();
    }

    @Test
    void testSendOwnerBlockedEmailLogsTheReservationsAndNotTheAddress() {
        // 1.Arrange
        final OwnerListingEmailServiceImpl service = serviceSendingWith(new RecordingJavaMailSender());

        // 2.Act
        service.sendOwnerBlockedEmail(blockedPayload());

        // 3.Assert
        Assertions.assertEquals(
                List.of("INFO Owner-blocked email queued (overdue refund proof reservation ids=[41, 42])"),
                RecordingLogProvider.entries());
    }

    @Test
    void testSendOwnerBlockedEmailRejectedBySmtpLogsTheReservationsAndNotTheAddress() {
        // 1.Arrange
        final OwnerListingEmailServiceImpl service = serviceSendingWith(new RejectingJavaMailSender());

        // 2.Act
        service.sendOwnerBlockedEmail(blockedPayload());

        // 3.Assert
        final String log = String.join("\n", RecordingLogProvider.entries());
        Assertions.assertTrue(log.startsWith(
                "ERROR Failed to queue owner-blocked email (overdue refund proof reservation ids=[41, 42])"), log);
        Assertions.assertFalse(log.contains("owner@test.com"), log);
    }

    private static OwnerListingEmailServiceImpl serviceSendingWith(final JavaMailSender sender) {
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        return new OwnerListingEmailServiceImpl(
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
