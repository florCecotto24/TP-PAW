package ar.edu.itba.paw.mail;

import javax.mail.Message;
import javax.mail.MessagingException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

import ar.edu.itba.paw.exception.email.EmailMessagingException;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;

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
}
