package ar.edu.itba.paw.services.email;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import javax.mail.MessagingException;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.templateresolver.DefaultTemplateResolver;

import ar.edu.itba.paw.mail.MailDispatchSupport;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.models.email.admin.AdminInvitationEmailPayload;
import ar.edu.itba.paw.models.email.admin.AdminPromotedEmailPayload;
import ar.edu.itba.paw.models.email.user.EmailVerificationCodeEmailPayload;
import ar.edu.itba.paw.models.email.user.PasswordResetCodeEmailPayload;
import ar.edu.itba.paw.policy.VerificationCodePolicy;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.support.RejectingJavaMailSender;

class UserAccountEmailSenderTest {

    private record SentMail(String to, String subject, String html) { }

    @BeforeEach
    void setUp() {
        RecordingLogProvider.clear();
    }

    @Test
    void testSendAdminPromotedLogsTheUserIdAndNotTheAddress() {
        // 1.Arrange
        final UserAccountEmailSender service = serviceSendingWith(new RecordingJavaMailSender());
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
        final UserAccountEmailSender service = serviceSendingWith(new RejectingJavaMailSender());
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

    @Test
    void testSendPasswordResetCodeMailsTheCodeToTheAccount() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final UserAccountEmailSender service = serviceRendering("code", sender);

        // 2.Act
        service.sendPasswordResetCode(PasswordResetCodeEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("user@test.com")
                .code("123456")
                .build());

        // 3.Assert
        Assertions.assertEquals(
                List.of(new SentMail("user@test.com", "mail.passwordReset.subject", "123456")), sentBy(sender));
    }

    @Test
    void testSendEmailVerificationCodeMailsTheCodeToTheAccount() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final UserAccountEmailSender service = serviceRendering("code", sender);

        // 2.Act
        service.sendEmailVerificationCode(EmailVerificationCodeEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("user@test.com")
                .code("654321")
                .build());

        // 3.Assert
        Assertions.assertEquals(
                List.of(new SentMail("user@test.com", "mail.emailVerification.subject", "654321")), sentBy(sender));
    }

    @Test
    void testSendAdminPromotedMailsTheNewAdminWhoPromotedThem() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final UserAccountEmailSender service = serviceRendering("grantedByFullName", sender);

        // 2.Act
        service.sendAdminPromoted(AdminPromotedEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("admin@test.com")
                .recipientFullName("Admin Name")
                .grantedByFullName("Granter Name")
                .targetUserId(7L)
                .build());

        // 3.Assert
        Assertions.assertEquals(
                List.of(new SentMail("admin@test.com", "mail.adminPromoted.subject", "Granter Name")),
                sentBy(sender));
    }

    @Test
    void testSendAdminInvitationSaysHowLongTheCodeLasts() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final UserAccountEmailSender service = serviceRendering("codeTtlMinutes", sender);

        // 2.Act
        service.sendAdminInvitation(AdminInvitationEmailPayload.builder()
                .messageLocale(Locale.ENGLISH)
                .recipientEmail("admin@test.com")
                .recipientFullName("Admin Name")
                .build());

        // 3.Assert
        Assertions.assertEquals(
                List.of(new SentMail("admin@test.com", "mail.adminInvitation.subject", "15")), sentBy(sender));
    }

    private static UserAccountEmailSender serviceSendingWith(final JavaMailSender sender) {
        return serviceWith(sender, new TemplateEngine());
    }

    /** Renders every template as the bare {@code variable}, so a test reads the value the mail carries. */
    private static UserAccountEmailSender serviceRendering(final String variable, final JavaMailSender sender) {
        final DefaultTemplateResolver variableOnly = new DefaultTemplateResolver();
        variableOnly.setTemplate("[(${" + variable + "})]");
        final TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(variableOnly);
        return serviceWith(sender, engine);
    }

    private static UserAccountEmailSender serviceWith(final JavaMailSender sender, final TemplateEngine engine) {
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        return new UserAccountEmailSender(
                new MailDispatchSupport(new StandardEnvironment(), sender, messages, urls),
                urls, messages, engine, VerificationCodePolicy.fromValidatedConfiguration(6, 15));
    }

    private static List<SentMail> sentBy(final RecordingJavaMailSender sender) {
        return sender.sent().stream().map(UserAccountEmailSenderTest::read).toList();
    }

    private static SentMail read(final MimeMessage message) {
        try {
            return new SentMail(
                    InternetAddress.toString(message.getAllRecipients()),
                    message.getSubject(),
                    (String) ((MimeMultipart) message.getContent()).getBodyPart(0).getContent());
        } catch (final MessagingException | IOException e) {
            throw new AssertionError(e);
        }
    }
}
