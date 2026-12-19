package ar.edu.itba.paw.services.email;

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
import ar.edu.itba.paw.models.email.admin.AdminPromotedEmailPayload;
import ar.edu.itba.paw.models.email.user.PasswordResetCodeEmailPayload;
import ar.edu.itba.paw.policy.VerificationCodePolicy;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.support.RejectingJavaMailSender;

class UserAccountEmailServiceImplTest {

    @BeforeEach
    void setUp() {
        RecordingLogProvider.clear();
    }

    @Test
    void testSendAdminPromotedLogsTheUserIdAndNotTheAddress() {
        // 1.Arrange
        final UserAccountEmailServiceImpl service = serviceSendingWith(new RecordingJavaMailSender());
        final AdminPromotedEmailPayload payload = AdminPromotedEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("admin@test.com")
                .recipientFullName("Admin Name")
                .grantedByFullName("Granter Name")
                .targetUserId(7L)
                .build();

        // 2.Act
        service.sendAdminPromoted(payload);

        // 3.Assert
        Assertions.assertEquals(
                List.of("INFO Admin promoted email sent (target user id=7)"), RecordingLogProvider.entries());
    }

    @Test
    void testSendPasswordResetCodeRejectedBySmtpLogsTheFailureWithoutTheAddress() {
        // 1.Arrange
        final UserAccountEmailServiceImpl service = serviceSendingWith(new RejectingJavaMailSender());
        final PasswordResetCodeEmailPayload payload = PasswordResetCodeEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("user@test.com")
                .code("123456")
                .build();

        // 2.Act
        service.sendPasswordResetCode(payload);

        // 3.Assert
        final String log = String.join("\n", RecordingLogProvider.entries());
        Assertions.assertTrue(log.startsWith("ERROR Failed to send password reset code"), log);
        Assertions.assertFalse(log.contains("user@test.com"), log);
    }

    private static UserAccountEmailServiceImpl serviceSendingWith(final JavaMailSender sender) {
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        return new UserAccountEmailServiceImpl(
                new MailDispatchSupport(new StandardEnvironment(), sender, messages, urls),
                urls, messages, new TemplateEngine(), VerificationCodePolicy.fromValidatedConfiguration(6, 15));
    }
}
