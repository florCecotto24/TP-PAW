package ar.edu.itba.paw.models.domain.reservation;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ReservationStatusTest {

    @ParameterizedTest
    @CsvSource({
        "PENDING, false", "ACCEPTED, false", "STARTED, false", "FINISHED, false",
        "CANCELLED, false", "CANCELLED_DUE_TO_MISSING_PAYMENT_PROOF, false",
        "CANCELLED_BY_RIDER, true", "CANCELLED_BY_OWNER, true", "CANCELLED_BY_ADMIN, true"
    })
    void testMayOweRefundOnlyWhenSomebodyCancelled(final Reservation.Status status, final boolean expected) {
        // 1.Arrange / 2.Act
        final boolean mayOwe = status.mayOweRefund();

        // 3.Assert
        Assertions.assertEquals(expected, mayOwe);
    }

    @ParameterizedTest
    @CsvSource({
        "PENDING, false", "ACCEPTED, false", "STARTED, false", "FINISHED, false",
        "CANCELLED, true", "CANCELLED_DUE_TO_MISSING_PAYMENT_PROOF, true",
        "CANCELLED_BY_RIDER, true", "CANCELLED_BY_OWNER, true", "CANCELLED_BY_ADMIN, true"
    })
    void testIsCancelledStatusCoversEveryCancellation(final Reservation.Status status, final boolean expected) {
        // 1.Arrange / 2.Act
        final boolean cancelled = Reservation.isCancelledStatus(status);

        // 3.Assert
        Assertions.assertEquals(expected, cancelled);
    }
}
