package ar.edu.itba.paw.services.support;

import java.util.Map;

import javax.mail.MessagingException;
import javax.mail.SendFailedException;
import javax.mail.internet.MimeMessage;

import org.springframework.mail.MailSendException;

/** Mail sender whose SMTP server rejects every message, quoting the recipient as a real one does. */
public final class RejectingJavaMailSender extends RecordingJavaMailSender {

    @Override
    public void send(final MimeMessage mimeMessage) {
        try {
            final SendFailedException rejection = new SendFailedException(
                    "550 5.1.1 <" + mimeMessage.getAllRecipients()[0] + ">: Recipient address rejected");
            throw new MailSendException(Map.of(mimeMessage, rejection));
        } catch (final MessagingException e) {
            throw new IllegalStateException(e);
        }
    }
}
