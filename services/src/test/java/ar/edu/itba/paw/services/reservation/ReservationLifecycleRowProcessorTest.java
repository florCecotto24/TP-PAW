package ar.edu.itba.paw.services.reservation;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.services.review.ReviewService;

@ExtendWith(MockitoExtension.class)
class ReservationLifecycleRowProcessorTest {

    private static final long RESERVATION_ID = 30L;

    @Mock
    private ReservationService reservationService;

    @Mock
    private ReservationMessageService reservationMessageService;

    @Mock
    private ReviewService reviewService;

    @InjectMocks
    private ReservationLifecycleRowProcessor rowProcessor;

    @Test
    void testAutoSkipRiderReviewFailsWhenTheReservationCannotBeLocked() {
        // 1.Arrange
        final IllegalStateException lockFailure = new IllegalStateException("lock timeout");
        Mockito.doThrow(lockFailure).when(reservationService).lockReservation(RESERVATION_ID);

        // 2.Act
        final IllegalStateException thrown = Assertions.assertThrows(
                IllegalStateException.class, () -> rowProcessor.autoSkipRiderReview(10L, RESERVATION_ID));

        // 3.Assert
        Assertions.assertSame(lockFailure, thrown);
    }

    @Test
    void testAutoSkipOwnerReviewFailsWhenTheReservationCannotBeLocked() {
        // 1.Arrange
        final IllegalStateException lockFailure = new IllegalStateException("lock timeout");
        Mockito.doThrow(lockFailure).when(reservationService).lockReservation(RESERVATION_ID);

        // 2.Act
        final IllegalStateException thrown = Assertions.assertThrows(
                IllegalStateException.class, () -> rowProcessor.autoSkipOwnerReview(20L, RESERVATION_ID));

        // 3.Assert
        Assertions.assertSame(lockFailure, thrown);
    }
}
