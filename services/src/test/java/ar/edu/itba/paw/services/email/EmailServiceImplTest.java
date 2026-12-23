package ar.edu.itba.paw.services.email;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import javax.mail.internet.MimeMessage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.thymeleaf.TemplateEngine;

import ar.edu.itba.paw.mail.MailDispatchSupport;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.models.email.user.EmailVerificationCodeEmailPayload;
import ar.edu.itba.paw.models.email.user.PasswordResetCodeEmailPayload;
import ar.edu.itba.paw.policy.VerificationCodePolicy;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;

/** The mails go through the real account sender to an in-memory mailbox, so each test reads what was delivered. */
class EmailServiceImplTest {

    private static final String VERIFICATION_SUBJECT = "mail.emailVerification.subject";
    private static final String RESET_SUBJECT = "mail.passwordReset.subject";

    private RecordingJavaMailSender mailbox;
    private EmailServiceImpl emailService;

    static Stream<Method> sendMethods() {
        return Arrays.stream(EmailService.class.getMethods());
    }

    @BeforeEach
    void setUp() {
        mailbox = new RecordingJavaMailSender();
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        emailService = new EmailServiceImpl(
                Mockito.mock(ReservationEmailSender.class),
                Mockito.mock(OwnerListingEmailSender.class),
                new UserAccountEmailSender(
                        new MailDispatchSupport(new StandardEnvironment(), mailbox, messages, urls),
                        urls, messages, new TemplateEngine(), VerificationCodePolicy.fromValidatedConfiguration(6, 15)));
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void testWithoutATransactionTheMailIsDeliveredAtOnce() throws Exception {
        // 1.Arrange — no transaction synchronization is active

        // 2.Act
        sendResetCode();

        // 3.Assert
        Assertions.assertEquals(List.of(RESET_SUBJECT), deliveredSubjects());
    }

    @Test
    void testInsideATransactionNothingIsDeliveredBeforeTheCommit() throws Exception {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();

        // 2.Act
        sendResetCode();

        // 3.Assert
        Assertions.assertEquals(List.of(), deliveredSubjects());
    }

    @Test
    void testTheMailsOfATransactionAreDeliveredAfterTheCommitInTheirOrder() throws Exception {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();
        sendVerificationCode();
        sendResetCode();

        // 2.Act
        commit();

        // 3.Assert
        Assertions.assertEquals(List.of(VERIFICATION_SUBJECT, RESET_SUBJECT), deliveredSubjects());
    }

    @Test
    void testTheMailOfATransactionThatRollsBackIsNotDelivered() throws Exception {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();
        sendResetCode();

        // 2.Act
        rollBack();

        // 3.Assert
        Assertions.assertEquals(List.of(), deliveredSubjects());
    }

    @ParameterizedTest
    @MethodSource("sendMethods")
    void testEveryMailOfATransactionIsLeftForItsCommit(final Method method) throws Exception {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();

        // 2.Act
        method.invoke(emailService, new Object[method.getParameterCount()]);

        // 3.Assert
        Assertions.assertEquals(1, TransactionSynchronizationManager.getSynchronizations().size());
    }

    private void sendVerificationCode() {
        emailService.sendEmailVerificationCode(EmailVerificationCodeEmailPayload.builder()
                .messageLocale(Locale.ENGLISH).recipientEmail("user@test.com").code("654321").build());
    }

    private void sendResetCode() {
        emailService.sendPasswordResetCode(PasswordResetCodeEmailPayload.builder()
                .messageLocale(Locale.ENGLISH).recipientEmail("user@test.com").code("123456").build());
    }

    private List<String> deliveredSubjects() throws Exception {
        final List<String> subjects = new ArrayList<>();
        for (final MimeMessage message : mailbox.sent()) {
            subjects.add(message.getSubject());
        }
        return subjects;
    }

    private static void commit() {
        for (final TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCommit();
            synchronization.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        }
    }

    private static void rollBack() {
        for (final TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }
    }
}
