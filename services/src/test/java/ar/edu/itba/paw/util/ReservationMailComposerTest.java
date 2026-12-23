package ar.edu.itba.paw.util;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.email.reservation.ReservationMailPayload;
import ar.edu.itba.paw.policy.MoneyFormatPolicy;
import ar.edu.itba.paw.services.support.RecordingEmailService;
import ar.edu.itba.paw.services.support.RecordingLogProvider;
import ar.edu.itba.paw.services.user.UserLocaleService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.util.format.MoneyFormat;

@ExtendWith(MockitoExtension.class)
class ReservationMailComposerTest {

    @Mock
    private UserService userService;

    @Mock
    private UserLocaleService userLocaleService;

    @Test
    void testACreatedReservationIsQueuedForMailing() {
        // 1.Arrange
        final RecordingEmailService mails = RecordingEmailService.create();
        final Reservation reservation = pendingReservation();

        // 2.Act
        composerMailingTo(mails, reservation).sendReservationCreatedEmail(
                7L, 10L, reservation, reservation.getCar(), null, "1234567890123456789012");

        // 3.Assert
        Assertions.assertEquals(List.of(41L),
                mails.mailedReservationRequests().stream().map(ReservationMailPayload::getReservationId).toList());
    }

    @Test
    void testSendReservationCreatedEmailLogsTheRiderIdAndNotTheAddress() {
        // 1.Arrange
        final Reservation reservation = pendingReservation();
        final ReservationMailComposer composer = composerMailingTo(RecordingEmailService.create(), reservation);
        RecordingLogProvider.clear();

        // 2.Act
        composer.sendReservationCreatedEmail(7L, 10L, reservation, reservation.getCar(), null, "1234567890123456789012");

        // 3.Assert
        final String log = String.join("\n", RecordingLogProvider.entries());
        Assertions.assertTrue(log.contains("user id=7"), log);
        Assertions.assertFalse(log.contains("rider@test.com"), log);
    }

    @Test
    void testAPendingRequestMailHidesTheDoorNumberFromTheRider() {
        // 1.Arrange — no payment receipt yet
        final RecordingEmailService mails = RecordingEmailService.create();
        final Reservation reservation = pendingReservation();

        // 2.Act
        composerMailingTo(mails, reservation).sendReservationCreatedEmail(
                7L, 10L, reservation, reservation.getCar(), pickupAt(reservation.getCar(), "Av. Corrientes", "1234"),
                "1234567890123456789012");

        // 3.Assert
        Assertions.assertEquals("Av. Corrientes", mails.mailedReservationRequests().get(0).getRiderHandoverLocation());
    }

    @Test
    void testAPendingRequestMailShowsTheOwnerTheFullAddress() {
        // 1.Arrange
        final RecordingEmailService mails = RecordingEmailService.create();
        final Reservation reservation = pendingReservation();

        // 2.Act
        composerMailingTo(mails, reservation).sendReservationCreatedEmail(
                7L, 10L, reservation, reservation.getCar(), pickupAt(reservation.getCar(), "Av. Corrientes", "1234"),
                "1234567890123456789012");

        // 3.Assert
        Assertions.assertEquals(
                "Av. Corrientes 1234", mails.mailedReservationRequests().get(0).getOwnerHandoverLocation());
    }

    @Test
    void testAnEditMailIsSkippedWhenTheOwnerHasNoCbu() {
        // 1.Arrange
        final RecordingEmailService mails = RecordingEmailService.create();
        final Reservation reservation = pendingReservation();

        // 2.Act
        editComposerMailingTo(mails).sendReservationEditedEmail(reservation, pickupAt(reservation.getCar(), "Av. Corrientes", "1234"));

        // 3.Assert
        Assertions.assertTrue(mails.mailedReservationRequests().isEmpty());
    }

    @Test
    void testAnEditMailCarriesTheCbuOfTheLoadedOwner() {
        // 1.Arrange
        final RecordingEmailService mails = RecordingEmailService.create();
        final Reservation reservation = pendingReservation();
        reservation.getCar().getOwner().setCbu("1234567890123456789012");
        Mockito.when(userLocaleService.resolveMailLocaleFor(reservation.getRider())).thenReturn(Locale.ENGLISH);
        Mockito.when(userLocaleService.resolveMailLocaleFor(reservation.getCar().getOwner()))
                .thenReturn(Locale.ENGLISH);

        // 2.Act
        editComposerMailingTo(mails).sendReservationEditedEmail(
                reservation, pickupAt(reservation.getCar(), "Av. Corrientes", "1234"));

        // 3.Assert
        Assertions.assertEquals("1234567890123456789012", mails.mailedReservationRequests().get(0).getOwnerCbu());
    }

    @Test
    void testAnAdminPauseIsMailedAsACancellationOfTheAdmin() {
        // 1.Arrange
        final RecordingEmailService mails = RecordingEmailService.create();
        final Reservation reservation = pendingReservation();
        reservation.setStatus(Reservation.Status.CANCELLED_BY_ADMIN);
        Mockito.when(userLocaleService.resolveMailLocaleFor(reservation.getRider())).thenReturn(Locale.ENGLISH);
        Mockito.when(userLocaleService.resolveMailLocaleFor(reservation.getCar().getOwner()))
                .thenReturn(Locale.ENGLISH);

        // 2.Act
        editComposerMailingTo(mails).sendCancellationEmail(
                reservation, pickupAt(reservation.getCar(), "Av. Corrientes", "1234"), true);

        // 3.Assert
        Assertions.assertEquals(
                Reservation.Status.CANCELLED_BY_ADMIN, mails.mailedCancellations().get(0).getCancellationStatus());
    }

    @Test
    void testAReviewInviteLinksToTheReviewFormOfTheReservation() {
        // 1.Arrange
        final Reservation reservation = pendingReservation();
        Mockito.when(userLocaleService.resolveMailLocaleFor(reservation.getRider())).thenReturn(Locale.ENGLISH);

        // 2.Act
        final String path = editComposerMailingTo(RecordingEmailService.create())
                .buildRiderReviewInvitePayload(reservation).orElseThrow().getReviewSectionPath();

        // 3.Assert
        Assertions.assertEquals("/my-reservations/41#review", path);
    }

    /** The rider and owner of the edited reservation are already loaded, so no user is looked up. */
    private ReservationMailComposer editComposerMailingTo(final RecordingEmailService mails) {
        return new ReservationMailComposer(
                userService, userLocaleService, mails, new ReservationServiceSupport(null),
                new CarAvailabilityAddressFormatterImpl(null),
                new MoneyFormat(MoneyFormatPolicy.fromValidatedConfiguration("ARS", "es-AR", 2, 2)));
    }

    private ReservationMailComposer composerMailingTo(
            final RecordingEmailService mails, final Reservation reservation) {
        final User rider = reservation.getRider();
        final User owner = reservation.getCar().getOwner();
        Mockito.when(userService.getUserById(7L)).thenReturn(Optional.of(rider));
        Mockito.when(userLocaleService.resolveMailLocaleFor(rider)).thenReturn(Locale.ENGLISH);
        Mockito.when(userLocaleService.resolveMailLocaleFor(owner)).thenReturn(Locale.ENGLISH);
        return new ReservationMailComposer(
                userService, userLocaleService, mails, null, new CarAvailabilityAddressFormatterImpl(null),
                new MoneyFormat(MoneyFormatPolicy.fromValidatedConfiguration("ARS", "es-AR", 2, 2)));
    }

    private static Reservation pendingReservation() {
        final User rider = User.identities(7L, "rider@test.com", "Rider", "Name");
        final User owner = User.identities(8L, "owner@test.com", "Owner", "Name");
        final OffsetDateTime start = OffsetDateTime.parse("2026-05-01T10:00:00Z");
        final Car car = Car.builder()
                .id(10L).owner(owner).plate("AB123CD").powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL).status(Car.Status.ACTIVE)
                .createdAt(start).updatedAt(start).build();
        return Reservation.builder()
                .id(41L).rider(rider).car(car).startDate(start).endDate(start.plusDays(2))
                .status(Reservation.Status.PENDING).createdAt(start).updatedAt(start)
                .totalPrice(new BigDecimal("100.00")).build();
    }

    private static CarAvailability pickupAt(final Car car, final String street, final String number) {
        return CarAvailability.builder()
                .car(car).startInclusive(LocalDate.of(2026, 5, 1)).endInclusive(LocalDate.of(2026, 5, 10))
                .dayPrice(new BigDecimal("50.00")).startPointStreet(street).startPointNumber(number)
                .createdAt(OffsetDateTime.parse("2026-04-01T10:00:00Z"))
                .updatedAt(OffsetDateTime.parse("2026-04-01T10:00:00Z")).build();
    }
}
