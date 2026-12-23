package ar.edu.itba.paw.services.email;


import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import java.io.IOException;

import javax.mail.Message;
import javax.mail.MessagingException;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;
import javax.mail.internet.MimeUtility;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.ITemplateContext;
import org.thymeleaf.messageresolver.IMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.email.reservation.ReservationCancellationEmailPayload;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.models.email.reservation.chat.ReservationChatDigestConversationEntry;
import ar.edu.itba.paw.models.email.reservation.chat.ReservationChatDigestEmailPayload;
import ar.edu.itba.paw.models.email.reservation.chat.ReservationChatDigestMessageEntry;
import ar.edu.itba.paw.mail.MailDispatchSupport;
import ar.edu.itba.paw.mail.MailPublicUrls;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.services.support.RecordingJavaMailSender;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.support.RejectingJavaMailSender;

@ExtendWith(MockitoExtension.class)
public class ReservationEmailSenderTest {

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

    // State-based fake mail sender instead of a mocked JavaMailSender. The fake also produces real
    // MimeMessage instances so the production pipeline runs end-to-end against test inputs.
    private RecordingJavaMailSender mailSender;
    private MailDispatchSupport mailDispatch;
    private ReservationEmailSender emailService;

    @BeforeEach
    public void setUp() {
        mailSender = new RecordingJavaMailSender();
        mailDispatch = new MailDispatchSupport(environment, mailSender, emailMessageSource, mailPublicUrls);
        emailService = new ReservationEmailSender(
                mailDispatch,
                mailPublicUrls,
                emailMessageSource,
                htmlTemplateEngine,
                reservationTimingPolicy);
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
        // 1.Arrange
        Mockito.when(mailPublicUrls.absolutePath("/"))
                .thenReturn("http://localhost/");
        Mockito.when(mailPublicUrls.absolutePathWithSelf("/my-reservations/1", "reservations", 1L))
                .thenReturn(RIDER_RESERVATION_URL);
        Mockito.when(mailPublicUrls.absolutePathWithSelf("/my-reservations/1?role=owner", "reservations", 1L))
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
        Mockito.when(emailMessageSource.getMessage(SUBJECT_KEY_RIDER, new Object[] { vehicleLabel }, locale))
                .thenReturn(subjectRider);
        Mockito.when(emailMessageSource.getMessage(SUBJECT_KEY_OWNER, new Object[] { vehicleLabel }, locale))
                .thenReturn(subjectOwner);
        // The engine gets the Context the service builds, so only its template is fixed.
        Mockito.when(htmlTemplateEngine.process(Mockito.eq(TEMPLATE_RIDER), Mockito.isA(Context.class)))
                .thenReturn("<html>rider</html>");
        Mockito.when(htmlTemplateEngine.process(Mockito.eq(TEMPLATE_OWNER), Mockito.isA(Context.class)))
                .thenReturn("<html>owner</html>");

        // 2.Act
        emailService.sendReservationConfirmationEmail(payload);

        // 3.Assert
        final List<SentMail> sent = mailSender.sent().stream().map(ReservationEmailSenderTest::toSentMail).toList();
        Assertions.assertIterableEquals(
                List.of(new SentMail(riderEmail, subjectRider), new SentMail(ownerEmail, subjectOwner)),
                sent);
    }

    @Test
    public void testSendReservationConfirmationEmailLinksTheOwnerToHerReservation() {
        // 1.Arrange
        stubReservationMailUrlsAndSender();
        Mockito.when(emailMessageSource.getMessage(
                        SUBJECT_KEY_RIDER, new Object[] { "brandTest modelTest" }, Locale.ENGLISH))
                .thenReturn("Subject rider");
        Mockito.when(emailMessageSource.getMessage(
                        SUBJECT_KEY_OWNER, new Object[] { "brandTest modelTest" }, Locale.ENGLISH))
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
                        SUBJECT_KEY_CANCELLED, new Object[] { "brandTest modelTest" }, Locale.ENGLISH))
                .thenReturn("Subject cancelled");
        Mockito.when(emailMessageSource.getMessage("mail.reservationCancelled.introRider.byRider", null, Locale.ENGLISH))
                .thenReturn("You cancelled");
        Mockito.when(emailMessageSource.getMessage("mail.reservationCancelled.introOwner.byRider", null, Locale.ENGLISH))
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

    @Test
    public void testSendReservationConfirmationEmailShowsTheOwnerHerFullHandoverAddress() {
        // 1.Arrange
        stubReservationMailUrlsAndSender();
        Mockito.when(emailMessageSource.getMessage(
                        SUBJECT_KEY_RIDER, new Object[] { "brandTest modelTest" }, Locale.ENGLISH))
                .thenReturn("Subject rider");
        Mockito.when(emailMessageSource.getMessage(
                        SUBJECT_KEY_OWNER, new Object[] { "brandTest modelTest" }, Locale.ENGLISH))
                .thenReturn("Subject owner");
        Mockito.when(htmlTemplateEngine.process(Mockito.eq(TEMPLATE_RIDER), Mockito.isA(Context.class)))
                .thenReturn("<html>rider</html>");
        Mockito.when(htmlTemplateEngine.process(Mockito.eq(TEMPLATE_OWNER), Mockito.isA(Context.class)))
                .thenAnswer(invocation -> invocation.getArgument(1, Context.class).getVariable("deliveryLocation"));

        // 2.Act
        emailService.sendReservationConfirmationEmail(reservationPayload());

        // 3.Assert
        Assertions.assertEquals("Av. Corrientes 1234", htmlSentTo("owner@test.com"));
    }

    @Test
    public void testSendReservationCancellationEmailShowsTheOwnerHerFullHandoverAddress() {
        // 1.Arrange
        stubReservationMailUrlsAndSender();
        Mockito.when(emailMessageSource.getMessage(
                        SUBJECT_KEY_CANCELLED, new Object[] { "brandTest modelTest" }, Locale.ENGLISH))
                .thenReturn("Subject cancelled");
        Mockito.when(emailMessageSource.getMessage("mail.reservationCancelled.introRider.byRider", null, Locale.ENGLISH))
                .thenReturn("You cancelled");
        Mockito.when(emailMessageSource.getMessage("mail.reservationCancelled.introOwner.byRider", null, Locale.ENGLISH))
                .thenReturn("The rider cancelled");
        Mockito.when(htmlTemplateEngine.process(
                        Mockito.eq(TEMPLATE_CANCELLATION_RIDER), Mockito.isA(Context.class)))
                .thenReturn("<html>rider</html>");
        Mockito.when(htmlTemplateEngine.process(
                        Mockito.eq(TEMPLATE_CANCELLATION_OWNER), Mockito.isA(Context.class)))
                .thenAnswer(invocation -> invocation.getArgument(1, Context.class).getVariable("deliveryLocation"));
        final ReservationCancellationEmailPayload payload = ReservationCancellationEmailPayload.builder()
                .mail(reservationPayload())
                .cancellationStatus(Reservation.Status.CANCELLED_BY_RIDER)
                .notifyOwnerCancellation(true)
                .build();

        // 2.Act
        emailService.sendReservationCancellationEmail(payload);

        // 3.Assert
        Assertions.assertEquals("Av. Corrientes 1234", htmlSentTo("owner@test.com"));
    }

    private void stubReservationMailUrlsAndSender() {
        Mockito.when(mailPublicUrls.absolutePath("/")).thenReturn("http://localhost/");
        Mockito.when(mailPublicUrls.absolutePathWithSelf("/my-reservations/1", "reservations", 1L))
                .thenReturn(RIDER_RESERVATION_URL);
        Mockito.when(mailPublicUrls.absolutePathWithSelf("/my-reservations/1?role=owner", "reservations", 1L))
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
                .riderHandoverLocation("Av. Corrientes")
                .ownerHandoverLocation("Av. Corrientes 1234")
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
    public void testAReservationReminderIsMailedToTheRider() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();

        // 2.Act
        serviceSendingWith(sender).sendReservationReminderEmail(reminderPayload());

        // 3.Assert
        Assertions.assertEquals(List.of("rider@test.com"), recipients(sender));
    }

    @Test
    public void testSendReservationReminderEmailLogsTheReservationAndNotTheAddress() {
        // 1.Arrange
        final ReservationEmailSender service = serviceSendingWith(new RecordingJavaMailSender());
        RecordingLogProvider.clear();

        // 2.Act
        service.sendReservationReminderEmail(reminderPayload());

        // 3.Assert
        final String log = String.join("\n", RecordingLogProvider.entries());
        Assertions.assertTrue(log.contains("reservation id=41"), log);
        Assertions.assertFalse(log.contains("rider@test.com"), log);
    }

    @Test
    public void testSendReservationReminderEmailRejectedBySmtpLogsTheReservationAndNotTheAddress() {
        // 1.Arrange
        final ReservationEmailSender service = serviceSendingWith(new RejectingJavaMailSender());
        RecordingLogProvider.clear();

        // 2.Act
        service.sendReservationReminderEmail(reminderPayload());

        // 3.Assert
        final String log = String.join("\n", RecordingLogProvider.entries());
        Assertions.assertTrue(
                log.startsWith("ERROR Failed to send reservation reminder email (reservation id=41)"), log);
        Assertions.assertFalse(log.contains("rider@test.com"), log);
    }

    @Test
    public void testACancellationIsMailedToTheRiderAndTheOwner() {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();

        // 2.Act
        serviceSendingWith(sender).sendReservationCancellationEmail(cancellationPayload(true));

        // 3.Assert
        Assertions.assertEquals(List.of("rider@test.com", "owner@test.com"), recipients(sender));
    }

    @Test
    public void testACancellationByAnAdminDoesNotSayThatTheOwnerCancelled() throws Exception {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final ReservationCancellationEmailPayload payload = ReservationCancellationEmailPayload.builder()
                .mail(reminderPayload())
                .cancellationStatus(Reservation.Status.CANCELLED_BY_ADMIN)
                .build();

        // 2.Act
        serviceRenderingTemplatesWith(sender).sendReservationCancellationEmail(payload);

        // 3.Assert
        final List<String> bodies = bodies(sender);
        Assertions.assertEquals(2, bodies.size());
        Assertions.assertTrue(
                bodies.stream().allMatch(body -> body.contains("because a Ryden administrator paused the car")),
                bodies.toString());
    }

    @Test
    public void testACancellationWithARefundIsNotMailedTwiceToTheOwner() {
        // 1.Arrange — the owner gets the refund obligation mail instead
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();

        // 2.Act
        serviceSendingWith(sender).sendReservationCancellationEmail(cancellationPayload(false));

        // 3.Assert
        Assertions.assertEquals(List.of("rider@test.com"), recipients(sender));
    }

    @Test
    public void testAnEditedReservationIsMailedAsAChange() throws Exception {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();

        // 2.Act
        serviceRenderingTemplatesWith(sender).sendReservationEditedEmail(reminderPayload());

        // 3.Assert
        Assertions.assertEquals(
                List.of("Reservation request changed — brandTest modelTest",
                        "Reservation request changed — brandTest modelTest"),
                subjects(sender));
    }

    @Test
    public void testAnEditedReservationTellsBothSidesTheDatesChanged() throws Exception {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();

        // 2.Act
        serviceRenderingTemplatesWith(sender).sendReservationEditedEmail(reminderPayload());

        // 3.Assert
        final List<String> bodies = bodies(sender);
        Assertions.assertTrue(bodies.get(0).contains("You changed the dates of your reservation request"));
        Assertions.assertTrue(bodies.get(1).contains("The rider changed the dates of a reservation request"));
    }

    @Test
    public void testANewReservationIsStillMailedAsARequest() throws Exception {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();

        // 2.Act
        serviceRenderingTemplatesWith(sender).sendReservationConfirmationEmail(reminderPayload());

        // 3.Assert
        final List<String> bodies = bodies(sender);
        Assertions.assertTrue(bodies.get(0).contains("We received your reservation request"));
        Assertions.assertTrue(bodies.get(1).contains("You have a new reservation request"));
    }

    @ParameterizedTest
    @CsvSource({"en, Sent a file", "es, Envió un archivo"})
    public void testAMessageWithOnlyAFileIsDescribedInTheLanguageOfTheDigest(
            final String language, final String expected) throws Exception {
        // 1.Arrange
        final RecordingJavaMailSender sender = new RecordingJavaMailSender();
        final ReservationChatDigestEmailPayload digest = ReservationChatDigestEmailPayload.builder()
                .messageLocale(Locale.forLanguageTag(language))
                .recipientEmail("rider@test.com")
                .recipientFullName("Rider Name")
                .totalMessageCount(1)
                .conversations(List.of(new ReservationChatDigestConversationEntry(
                        "brandTest modelTest", 41L, "http://localhost/my-reservations/41?chat=open",
                        List.of(new ReservationChatDigestMessageEntry("Owner Name", "", "01/05/2026 10:00", true)))))
                .build();

        // 2.Act
        serviceRenderingTemplatesWith(sender).sendReservationChatDigestEmail(digest);

        // 3.Assert
        Assertions.assertTrue(bodies(sender).get(0).contains(expected));
    }

    /** Renders the real templates with the real mail bundle, as the production engine does. */
    private static ReservationEmailSender serviceRenderingTemplatesWith(final JavaMailSender sender) {
        final ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("mail/messages/MailMessages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        final ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("mail/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        final TemplateEngine engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
        engine.setMessageResolver(new IMessageResolver() {
            @Override
            public String getName() {
                return "mail-bundle";
            }

            @Override
            public Integer getOrder() {
                return 0;
            }

            @Override
            public String resolveMessage(final ITemplateContext context, final Class<?> origin, final String key,
                                         final Object[] params) {
                return messages.getMessage(key, params, context.getLocale());
            }

            @Override
            public String createAbsentMessageRepresentation(final ITemplateContext context, final Class<?> origin,
                                                            final String key, final Object[] params) {
                return "??" + key + "??";
            }
        });
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        return new ReservationEmailSender(
                new MailDispatchSupport(new StandardEnvironment(), sender, messages, urls),
                urls, messages, engine, null);
    }

    private static List<String> subjects(final RecordingJavaMailSender sender) throws MessagingException {
        final List<String> subjects = new ArrayList<>();
        for (final MimeMessage message : sender.sent()) {
            subjects.add(message.getSubject());
        }
        return subjects;
    }

    private static List<String> bodies(final RecordingJavaMailSender sender) throws Exception {
        final List<String> bodies = new ArrayList<>();
        for (final MimeMessage message : sender.sent()) {
            final ByteArrayOutputStream raw = new ByteArrayOutputStream();
            try (InputStream decoded = MimeUtility.decode(
                    new ByteArrayInputStream(rawBytes(message)), "quoted-printable")) {
                decoded.transferTo(raw);
            }
            bodies.add(raw.toString(StandardCharsets.UTF_8));
        }
        return bodies;
    }

    private static byte[] rawBytes(final MimeMessage message) throws Exception {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        message.writeTo(out);
        return out.toByteArray();
    }

    private static ReservationCancellationEmailPayload cancellationPayload(final boolean notifyOwner) {
        return ReservationCancellationEmailPayload.builder()
                .mail(reminderPayload())
                .cancellationStatus(Reservation.Status.CANCELLED_BY_RIDER)
                .notifyOwnerCancellation(notifyOwner)
                .build();
    }

    private static List<String> recipients(final RecordingJavaMailSender sender) {
        return sender.sent().stream().map(ReservationEmailSenderTest::toSentMail).map(SentMail::to).toList();
    }

    private static ReservationEmailSender serviceSendingWith(final JavaMailSender sender) {
        final StaticMessageSource messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        final MailPublicUrls urls = new MailPublicUrls(new StandardEnvironment());
        return new ReservationEmailSender(
                new MailDispatchSupport(new StandardEnvironment(), sender, messages, urls),
                urls, messages, new TemplateEngine(), null);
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
