package ar.edu.itba.paw.services.email;


import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

import java.io.IOException;

import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.email.reservation.ReservationCancellationEmailPayload;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.mail.MailDispatchSupport;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.support.RejectingJavaMailSender;

@ExtendWith(MockitoExtension.class)
public class EmailServiceImplTest {

    private record SentMail(String to, String subject) { }

    private static final String TEMPLATE_RIDER = "html/reservation-confirmation-rider";
    private static final String TEMPLATE_OWNER = "html/reservation-confirmation-owner";
    private static final String SUBJECT_KEY_RIDER = "mail.reservationRequestSent.subject";
    private static final String SUBJECT_KEY_OWNER = "mail.reservationRequestReceived.subject";
    private static final String TEMPLATE_CANCELLATION_RIDER = "html/reservation-cancellation-rider";
    private static final String TEMPLATE_CANCELLATION_OWNER = "html/reservation-cancellation-owner";
    private static final String SUBJECT_KEY_CANCELLED = "mail.reservationCancelled.subject";
    private static final String RIDER_RESERVATION_URL = "http://localhost/my-reservations/1?self=%2Freservations%2F1";
    private static final String OWNER_RESERVATION_URL =
            "http://localhost/my-reservations/1?role=owner&self=%2Freservations%2F1";

    @Mock
    private Environment environment;

    @Mock
    private MailPublicUrls mailPublicUrls;

    @Mock
    private MessageSource emailMessageSource;

    @Mock
    private TemplateEngine htmlTemplateEngine;

    @Mock
    private ReservationTimingPolicy reservationTimingPolicy;

    @Mock
    private UserAccountEmailService userAccountEmailService;

    @Mock
    private OwnerListingEmailService ownerListingEmailService;

    // State-based fake mail sender instead of a mocked JavaMailSender. The fake also produces real
    // MimeMessage instances so the production pipeline runs end-to-end against test inputs.
    private RecordingJavaMailSender mailSender;
    private MailDispatchSupport mailDispatch;
    private EmailServiceImpl emailService;

    @BeforeEach
    public void setUp() {
        mailSender = new RecordingJavaMailSender();
        mailDispatch = new MailDispatchSupport(environment, mailSender, emailMessageSource, mailPublicUrls);
        emailService = new EmailServiceImpl(
                mailDispatch,
                mailPublicUrls,
                emailMessageSource,
                htmlTemplateEngine,
                reservationTimingPolicy,
                userAccountEmailService,
                ownerListingEmailService);
    }

    private static SentMail toSentMail(final MimeMessage message) {
        try {
            return new SentMail(
                    ((InternetAddress) message.getRecipients(Message.RecipientType.TO)[0]).getAddress(),
                    message.getSubject());
        } catch (final MessagingException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    public void testSendReservationConfirmationEmail() {
        Mockito.when(mailPublicUrls.absolutePath(Mockito.eq("/")))
                .thenReturn("http://localhost/");
        Mockito.when(mailPublicUrls.absolutePathWithSelf(
                        Mockito.eq("/my-reservations/1"), Mockito.eq("reservations"), Mockito.eq(1L)))
                .thenReturn(RIDER_RESERVATION_URL);
        Mockito.when(mailPublicUrls.absolutePathWithSelf(
                        Mockito.eq("/my-reservations/1?role=owner"), Mockito.eq("reservations"), Mockito.eq(1L)))
                .thenReturn(OWNER_RESERVATION_URL);

        final Locale locale = Locale.ENGLISH;
        final String riderEmail = "rider@test.com";
        final String riderName = "Rider Name";
        final long reservationId = 1L;
        final long carId = 10L;
        final String vehicleLabel = "brandTest modelTest";
        final OffsetDateTime startDate = OffsetDateTime.parse("2026-05-01T10:00:00Z");
        final OffsetDateTime endDate = OffsetDateTime.parse("2026-05-03T18:00:00Z");
        final String riderHandoverLocation = "pickupStreetTest";
        final String ownerName = "Owner Name";
        final String ownerEmail = "owner@test.com";
        final String subjectRider = "Subject rider brandTest modelTest";
        final String subjectOwner = "Subject owner brandTest modelTest";
        final String reservationTotal = "100.00";
        final String ownerCbu = "1234567890123456789012";
        final ReservationMailPayload payload = ReservationMailPayload.builder()
                .recipientEmail(riderEmail)
                .riderFullName(riderName)
                .reservationId(reservationId)
                .carId(carId)
                .vehicleLabel(vehicleLabel)
                .startDate(startDate)
                .endDate(endDate)
                .riderHandoverLocation(riderHandoverLocation)
                .ownerHandoverLocation(riderHandoverLocation + " (owner full)")
                .ownerFullName(ownerName)
                .ownerEmail(ownerEmail)
                .reservationTotal(reservationTotal)
                .riderMailLocale(locale)
                .ownerMailLocale(locale)
                .ownerCbu(ownerCbu)
                .build();

        Mockito.when(environment.getProperty("mail.server.username", "noreply@localhost"))
                .thenReturn("noreply@localhost");
        Mockito.when(environment.getProperty("mail.from.address", "noreply@localhost"))
                .thenReturn("noreply@app.test");
        Mockito.when(emailMessageSource.getMessage(
                        Mockito.eq(SUBJECT_KEY_RIDER), Mockito.eq(new Object[] { vehicleLabel }), Mockito.eq(locale)))
                .thenReturn(subjectRider);
        Mockito.when(emailMessageSource.getMessage(
                        Mockito.eq(SUBJECT_KEY_OWNER), Mockito.eq(new Object[] { vehicleLabel }), Mockito.eq(locale)))
                .thenReturn(subjectOwner);
        Mockito.when(htmlTemplateEngine.process(Mockito.eq(TEMPLATE_RIDER), Mockito.isA(Context.class)))
                .thenReturn("<html>rider</html>");
        Mockito.when(htmlTemplateEngine.process(Mockito.eq(TEMPLATE_OWNER), Mockito.isA(Context.class)))
                .thenReturn("<html>owner</html>");

        emailService.sendReservationConfirmationEmail(payload);

        final List<SentMail> sent = mailSender.sent().stream().map(EmailServiceImplTest::toSentMail).toList();
        Assertions.assertIterableEquals(
                List.of(new SentMail(riderEmail, subjectRider), new SentMail(ownerEmail, subjectOwner)),
                sent);
    }

    @Test
    public void testSendReservationConfirmationEmailLinksTheOwnerToHerReservation() {
        // 1.Arrange
        stubReservationMailUrlsAndSender();
        Mockito.when(emailMessageSource.getMessage(
                        Mockito.eq(SUBJECT_KEY_RIDER), Mockito.eq(new Object[] { "brandTest modelTest" }),
                        Mockito.eq(Locale.ENGLISH)))
                .thenReturn("Subject rider");
        Mockito.when(emailMessageSource.getMessage(
                        Mockito.eq(SUBJECT_KEY_OWNER), Mockito.eq(new Object[] { "brandTest modelTest" }),
                        Mockito.eq(Locale.ENGLISH)))
                .thenReturn("Subject owner");
        Mockito.when(htmlTemplateEngine.process(Mockito.eq(TEMPLATE_RIDER), Mockito.isA(Context.class)))
                .thenReturn("<html>rider</html>");
        Mockito.when(htmlTemplateEngine.process(Mockito.eq(TEMPLATE_OWNER), Mockito.isA(Context.class)))
                .thenAnswer(invocation -> linkTo(invocation.getArgument(1, Context.class), "ctaUrlOwner"));

        // 2.Act
        emailService.sendReservationConfirmationEmail(reservationPayload());

        // 3.Assert
        Assertions.assertEquals(linkTo(OWNER_RESERVATION_URL), htmlSentTo("owner@test.com"));
    }

    @Test
    public void testSendReservationCancellationEmailLinksTheOwnerToHerReservation() {
        // 1.Arrange
        stubReservationMailUrlsAndSender();
        Mockito.when(emailMessageSource.getMessage(
                        Mockito.eq(SUBJECT_KEY_CANCELLED), Mockito.eq(new Object[] { "brandTest modelTest" }),
                        Mockito.eq(Locale.ENGLISH)))
                .thenReturn("Subject cancelled");
        Mockito.when(emailMessageSource.getMessage(
                        Mockito.eq("mail.reservationCancelled.introRider.byRider"), Mockito.isNull(),
                        Mockito.eq(Locale.ENGLISH)))
                .thenReturn("You cancelled");
        Mockito.when(emailMessageSource.getMessage(
                        Mockito.eq("mail.reservationCancelled.introOwner.byRider"), Mockito.isNull(),
                        Mockito.eq(Locale.ENGLISH)))
                .thenReturn("The rider cancelled");
        Mockito.when(htmlTemplateEngine.process(
                        Mockito.eq(TEMPLATE_CANCELLATION_RIDER), Mockito.isA(Context.class)))
                .thenReturn("<html>rider</html>");
        Mockito.when(htmlTemplateEngine.process(
                        Mockito.eq(TEMPLATE_CANCELLATION_OWNER), Mockito.isA(Context.class)))
                .thenAnswer(invocation -> linkTo(invocation.getArgument(1, Context.class), "ctaUrl"));
        final ReservationCancellationEmailPayload payload = ReservationCancellationEmailPayload.builder()
                .mail(reservationPayload())
                .cancellationStatus(Reservation.Status.CANCELLED_BY_RIDER)
                .notifyOwnerCancellation(true)
                .build();

        // 2.Act
        emailService.sendReservationCancellationEmail(payload);

        // 3.Assert
        Assertions.assertEquals(linkTo(OWNER_RESERVATION_URL), htmlSentTo("owner@test.com"));
    }

    private void stubReservationMailUrlsAndSender() {
        Mockito.when(mailPublicUrls.absolutePath(Mockito.eq("/"))).thenReturn("http://localhost/");
        Mockito.when(mailPublicUrls.absolutePathWithSelf(
                        Mockito.eq("/my-reservations/1"), Mockito.eq("reservations"), Mockito.eq(1L)))
                .thenReturn(RIDER_RESERVATION_URL);
        Mockito.when(mailPublicUrls.absolutePathWithSelf(
                        Mockito.eq("/my-reservations/1?role=owner"), Mockito.eq("reservations"), Mockito.eq(1L)))
                .thenReturn(OWNER_RESERVATION_URL);
        Mockito.when(environment.getProperty("mail.server.username", "noreply@localhost"))
                .thenReturn("noreply@localhost");
        Mockito.when(environment.getProperty("mail.from.address", "noreply@localhost"))
                .thenReturn("noreply@app.test");
    }

    private static ReservationMailPayload reservationPayload() {
        return ReservationMailPayload.builder()
                .recipientEmail("rider@test.com")
                .riderFullName("Rider Name")
                .reservationId(1L)
                .carId(10L)
                .vehicleLabel("brandTest modelTest")
                .startDate(OffsetDateTime.parse("2026-05-01T10:00:00Z"))
                .endDate(OffsetDateTime.parse("2026-05-03T18:00:00Z"))
                .ownerFullName("Owner Name")
                .ownerEmail("owner@test.com")
                .reservationTotal("100.00")
                .riderMailLocale(Locale.ENGLISH)
                .ownerMailLocale(Locale.ENGLISH)
                .build();
    }

    private static String linkTo(final Context context, final String variable) {
        return linkTo((String) context.getVariable(variable));
    }

    private static String linkTo(final String url) {
        return "<a href=\"" + url + "\"></a>";
    }

    private String htmlSentTo(final String to) {
        try {
            for (final MimeMessage message : mailSender.sent()) {
                if (to.equals(((InternetAddress) message.getRecipients(Message.RecipientType.TO)[0]).getAddress())) {
                    return (String) ((MimeMultipart) message.getContent()).getBodyPart(0).getContent();
                }
            }
        } catch (final MessagingException | IOException e) {
            throw new AssertionError(e);
        }
        throw new AssertionError("No mail sent to " + to);
    }

    @Test
    public void testSendReservationReminderEmailLogsTheReservationAndNotTheAddress() {
        // 1.Arrange
        final EmailServiceImpl service = serviceSendingWith(new RecordingJavaMailSender());
        RecordingLogProvider.clear();

        // 2.Act
        service.sendReservationReminderEmail(reminderPayload());

        // 3.Assert
        Assertions.assertEquals(
                List.of("INFO Reservation reminder email sent (reservation id=41)"), RecordingLogProvider.entries());
    }

    @Test
    public void testSendReservationReminderEmailRejectedBySmtpLogsTheReservationAndNotTheAddress() {
        // 1.Arrange
        final EmailServiceImpl service = serviceSendingWith(new RejectingJavaMailSender());
        RecordingLogProvider.clear();

        // 2.Act
        service.sendReservationReminderEmail(reminderPayload());

        // 3.Assert
        final String log = String.join("\n", RecordingLogProvider.entries());
        Assertions.assertTrue(
                log.startsWith("ERROR Failed to send reservation reminder email (reservation id=41)"), log);
        Assertions.assertFalse(log.contains("rider@test.com"), log);
    }

    private static EmailServiceImpl serviceSendingWith(final JavaMailSender sender) {
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        return new EmailServiceImpl(
                new MailDispatchSupport(new StandardEnvironment(), sender, messages, urls),
                urls, messages, new TemplateEngine(), null, null, null);
    }

    private static ReservationMailPayload reminderPayload() {
        return ReservationMailPayload.builder()
                .recipientEmail("rider@test.com")
                .riderFullName("Rider Name")
                .reservationId(41L)
                .carId(10L)
                .vehicleLabel("brandTest modelTest")
                .startDate(OffsetDateTime.parse("2026-05-01T10:00:00Z"))
                .endDate(OffsetDateTime.parse("2026-05-03T18:00:00Z"))
                .ownerFullName("Owner Name")
                .ownerEmail("owner@test.com")
                .reservationTotal("100.00")
                .riderMailLocale(Locale.ENGLISH)
                .ownerMailLocale(Locale.ENGLISH)
                .build();
    }
}
