package ar.edu.itba.paw.services.email;

import java.lang.reflect.Method;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.mail.MessagingException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.thymeleaf.TemplateEngine;

import ar.edu.itba.paw.mail.MailDispatchSupport;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.models.email.admin.AdminPromotedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.OwnerBlockedEmailPayload;
import ar.edu.itba.paw.models.email.reservation.RiderReviewInviteEmailPayload;
import ar.edu.itba.paw.models.email.user.EmailVerificationCodeEmailPayload;
import ar.edu.itba.paw.models.email.user.PasswordResetCodeEmailPayload;
import ar.edu.itba.paw.policy.VerificationCodePolicy;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;

/** What reaches the mailbox, and when: the real senders run and only the SMTP server is replaced. */
class EmailServiceImplTest {

    private RecordingJavaMailSender mailbox;
    private EmailServiceImpl emailService;

    /** At least one mail of each group of senders, with the subject its recipient sees. */
    enum Mail {
        VERIFICATION_CODE("mail.emailVerification.subject",
                service -> service.sendEmailVerificationCode(EmailVerificationCodeEmailPayload.builder()
                        .messageLocale(Locale.ENGLISH).recipientEmail("user@test.com").code("654321").build())),
        PASSWORD_RESET_CODE("mail.passwordReset.subject",
                service -> service.sendPasswordResetCode(PasswordResetCodeEmailPayload.builder()
                        .messageLocale(Locale.ENGLISH).recipientEmail("user@test.com").code("123456").build())),
        ADMIN_PROMOTED("mail.adminPromoted.subject",
                service -> service.sendAdminPromoted(AdminPromotedEmailPayload.builder()
                        .messageLocale(Locale.ENGLISH).recipientEmail("admin@test.com").recipientFullName("Admin Name")
                        .grantedByFullName("Granter Name").targetUserId(7L).build())),
        OWNER_BLOCKED("mail.ownerBlocked.subject",
                service -> service.sendOwnerBlockedEmail(OwnerBlockedEmailPayload.builder()
                        .messageLocale(Locale.ENGLISH).recipientEmail("owner@test.com").ownerFullName("Owner Name")
                        .overdueReservations(List.of(new OwnerBlockedEmailPayload.OverdueRefundReservation(
                                41L, "brand model", OffsetDateTime.parse("2026-05-03T18:00:00Z"), "100.00")))
                        .build())),
        RIDER_REVIEW_INVITE("mail.riderReviewInvite.subject",
                service -> service.sendRiderReviewInviteEmail(RiderReviewInviteEmailPayload.builder()
                        .messageLocale(Locale.ENGLISH).recipientEmail("rider@test.com").riderFullName("Rider Name")
                        .vehicleLabel("brand model").reviewSectionPath("/my-reservations/41#review").build()));

        private final String subject;
        private final Consumer<EmailService> request;

        Mail(final String subject, final Consumer<EmailService> request) {
            this.subject = subject;
            this.request = request;
        }
    }

    static Stream<Method> sendMethods() {
        return Arrays.stream(EmailService.class.getMethods());
    }

    @BeforeEach
    void setUp() {
        mailbox = new RecordingJavaMailSender();
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        final MailDispatchSupport dispatch =
                new MailDispatchSupport(new StandardEnvironment(), mailbox, messages, urls);
        final TemplateEngine engine = new TemplateEngine();
        emailService = new EmailServiceImpl(
                new ReservationEmailSender(dispatch, urls, messages, engine, null),
                new OwnerListingEmailSender(dispatch, urls, messages, engine, null),
                new UserAccountEmailSender(dispatch, urls, messages, engine,
                        VerificationCodePolicy.fromValidatedConfiguration(6, 15)));
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @ParameterizedTest
    @EnumSource(Mail.class)
    void testWithoutATransactionTheMailArrivesAtOnce(final Mail mail) {
        // 1.Arrange — no transaction synchronization is active

        // 2.Act
        mail.request.accept(emailService);

        // 3.Assert
        Assertions.assertEquals(List.of(mail.subject), subjectsInTheMailbox());
    }

    @ParameterizedTest
    @EnumSource(Mail.class)
    void testInsideATransactionNothingArrivesBeforeTheCommit(final Mail mail) {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();

        // 2.Act
        mail.request.accept(emailService);

        // 3.Assert
        Assertions.assertEquals(List.of(), subjectsInTheMailbox());
    }

    @ParameterizedTest
    @EnumSource(Mail.class)
    void testInsideATransactionTheMailArrivesAfterTheCommit(final Mail mail) {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();
        mail.request.accept(emailService);

        // 2.Act
        commit();

        // 3.Assert
        Assertions.assertEquals(List.of(mail.subject), subjectsInTheMailbox());
    }

    @ParameterizedTest
    @EnumSource(Mail.class)
    void testInsideATransactionThatRollsBackTheMailNeverArrives(final Mail mail) {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();
        mail.request.accept(emailService);

        // 2.Act
        rollBack();

        // 3.Assert
        Assertions.assertEquals(List.of(), subjectsInTheMailbox());
    }

    @Test
    void testTwoMailsOfOneTransactionArriveInTheOrderTheyWereAsked() {
        // 1.Arrange
        TransactionSynchronizationManager.initSynchronization();
        Mail.VERIFICATION_CODE.request.accept(emailService);
        Mail.ADMIN_PROMOTED.request.accept(emailService);

        // 2.Act
        commit();

        // 3.Assert
        Assertions.assertEquals(
                List.of(Mail.VERIFICATION_CODE.subject, Mail.ADMIN_PROMOTED.subject), subjectsInTheMailbox());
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

    private List<String> subjectsInTheMailbox() {
        return mailbox.sent().stream().map(message -> {
            try {
                return message.getSubject();
            } catch (final MessagingException e) {
                throw new AssertionError(e);
            }
        }).toList();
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
