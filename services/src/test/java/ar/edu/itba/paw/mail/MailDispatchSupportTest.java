package ar.edu.itba.paw.mail;

import javax.mail.Message;
import javax.mail.MessagingException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.exception.email.EmailMessagingException;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.support.RejectingJavaMailSender;

class MailDispatchSupportTest {

    private RecordingJavaMailSender mailSender;
    private MailDispatchSupport mailDispatchSupport;

    @BeforeEach
    void setUp() {
        mailSender = new RecordingJavaMailSender();
        mailDispatchSupport = new MailDispatchSupport(new StandardEnvironment(), mailSender, null, null);
    }

    @Test
    void testSendEmailToADeletedAccountSendsNothing() throws EmailMessagingException {
        // 1.Arrange — the anonymized address of a deleted account, in the reserved .invalid domain.
        final String to = "deleted-7@invalid";

        // 2.Act
        mailDispatchSupport.sendEmail(to, "Subject", "<p>Body</p>");

        // 3.Assert
        Assertions.assertTrue(mailSender.sent().isEmpty());
    }

    @Test
    void testSendEmailToAnOrdinaryAddressSendsTheMessage() throws EmailMessagingException, MessagingException {
        // 1.Arrange
        final String to = "someone@example.com";

        // 2.Act
        mailDispatchSupport.sendEmail(to, "Subject", "<p>Body</p>");

        // 3.Assert
        Assertions.assertEquals(1, mailSender.sent().size());
        Assertions.assertEquals(to, mailSender.sent().get(0).getRecipients(Message.RecipientType.TO)[0].toString());
    }

    @Test
    void testSendEmailRejectedBySmtpKeepsTheReplyWithoutTheAddress() {
        // 1.Arrange
        final MailDispatchSupport rejecting =
                new MailDispatchSupport(new StandardEnvironment(), new RejectingJavaMailSender(), null, null);

        // 2.Act
        final EmailMessagingException failure = Assertions.assertThrows(EmailMessagingException.class,
                () -> rejecting.sendEmail("someone@example.com", "Subject", "<p>Body</p>"));

        // 3.Assert
        Assertions.assertTrue(failure.getMessage().contains("550 5.1.1 <[address]>: Recipient address rejected"));
        Assertions.assertFalse(failure.getMessage().contains("someone@example.com"));
        Assertions.assertNull(failure.getCause());
    }

    @Test
    void testSendEmailToAMalformedAddressLogsTheSubjectWithoutTheAddress() {
        // 1.Arrange
        RecordingLogProvider.clear();

        // 2.Act
        Assertions.assertThrows(EmailMessagingException.class,
                () -> mailDispatchSupport.sendEmail("someone@exa mple.com", "Subject", "<p>Body</p>"));

        // 3.Assert
        final String log = String.join("\n", RecordingLogProvider.entries());
        Assertions.assertTrue(log.startsWith("ERROR Error sending the email with subject \"Subject\""), log);
        Assertions.assertFalse(log.contains("someone@"), log);
    }
}
