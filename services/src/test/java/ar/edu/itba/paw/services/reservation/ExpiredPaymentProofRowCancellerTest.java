package ar.edu.itba.paw.services.reservation;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

@ExtendWith(MockitoExtension.class)
class ExpiredPaymentProofRowCancellerTest {

    private static final long RESERVATION_ID = 30L;
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-04-10T12:00:00Z");

    @Mock
    private ReservationService reservationService;

    @InjectMocks
    private ExpiredPaymentProofRowCanceller canceller;

    @Test
    void testACancelledReservationIsReturned() {
        // 1.Arrange
        Mockito.when(reservationService.cancelPendingMissingPaymentProofIfEligible(RESERVATION_ID, NOW)).thenReturn(1);
        final Reservation resolved = Mockito.mock(Reservation.class);
        Mockito.when(reservationService.getReservationById(RESERVATION_ID)).thenReturn(Optional.of(resolved));

        // 2.Act
        final Optional<Reservation> result = canceller.cancelExpiredReservation(RESERVATION_ID, NOW);

        // 3.Assert
        Assertions.assertEquals(Optional.of(resolved), result);
    }

    @Test
    void testAReservationPaidInTheMeantimeIsNotCancelled() {
        // 1.Arrange
        Mockito.when(reservationService.cancelPendingMissingPaymentProofIfEligible(RESERVATION_ID, NOW)).thenReturn(0);

        // 2.Act
        final Optional<Reservation> result = canceller.cancelExpiredReservation(RESERVATION_ID, NOW);

        // 3.Assert
        Assertions.assertEquals(Optional.empty(), result);
    }

    @Test
    void testAnAcceptedReservationIsReturned() {
        // 1.Arrange
        Mockito.when(reservationService.acceptPendingWithPaymentReceiptPastDeadline(RESERVATION_ID, NOW)).thenReturn(1);
        final Reservation resolved = Mockito.mock(Reservation.class);
        Mockito.when(reservationService.getReservationById(RESERVATION_ID)).thenReturn(Optional.of(resolved));

        // 2.Act
        final Optional<Reservation> result = canceller.acceptExpiredReservationWithReceipt(RESERVATION_ID, NOW);

        // 3.Assert
        Assertions.assertEquals(Optional.of(resolved), result);
    }

    @Test
    void testAReservationThatNoLongerQualifiesIsNotAccepted() {
        // 1.Arrange
        Mockito.when(reservationService.acceptPendingWithPaymentReceiptPastDeadline(RESERVATION_ID, NOW)).thenReturn(0);

        // 2.Act
        final Optional<Reservation> result = canceller.acceptExpiredReservationWithReceipt(RESERVATION_ID, NOW);

        // 3.Assert
        Assertions.assertEquals(Optional.empty(), result);
    }
}
