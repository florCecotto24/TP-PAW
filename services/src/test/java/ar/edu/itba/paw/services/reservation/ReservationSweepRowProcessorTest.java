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

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.services.user.UserService;

@ExtendWith(MockitoExtension.class)
class ReservationSweepRowProcessorTest {

    private static final long OWNER_ID = 100L;

    @Mock
    private ReservationService reservationService;

    @Mock
    private UserService userService;

    @InjectMocks
    private ReservationSweepRowProcessor rowProcessor;

    @Test
    void testBlockOwnerForRefundOverdueBlocksAnOwnerWhoStillOwesAReceipt() {
        // 1.Arrange
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(owner));
        Mockito.when(reservationService.countOverdueRefundProofsForOwner(
                Mockito.eq(OWNER_ID), Mockito.any(OffsetDateTime.class))).thenReturn(1L);

        // 2.Act
        final Optional<User> blocked = rowProcessor.blockOwnerForRefundOverdueIfEligible(OWNER_ID);

        // 3.Assert
        Assertions.assertEquals(Optional.of(owner), blocked);
    }

    @Test
    void testBlockOwnerForRefundOverdueSkipsAnOwnerWhoUploadedTheReceiptMeanwhile() {
        // 1.Arrange
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(owner));
        Mockito.when(reservationService.countOverdueRefundProofsForOwner(
                Mockito.eq(OWNER_ID), Mockito.any(OffsetDateTime.class))).thenReturn(0L);

        // 2.Act
        final Optional<User> blocked = rowProcessor.blockOwnerForRefundOverdueIfEligible(OWNER_ID);

        // 3.Assert
        Assertions.assertTrue(blocked.isEmpty());
    }

    @Test
    void testBlockOwnerForRefundOverdueSkipsAnOwnerBlockedMeanwhile() {
        // 1.Arrange
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        owner.block(UserBlockReason.ADMIN);
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(owner));

        // 2.Act
        final Optional<User> blocked = rowProcessor.blockOwnerForRefundOverdueIfEligible(OWNER_ID);

        // 3.Assert
        Assertions.assertTrue(blocked.isEmpty());
    }
}
