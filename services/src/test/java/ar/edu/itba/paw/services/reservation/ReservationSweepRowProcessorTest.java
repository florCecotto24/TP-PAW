package ar.edu.itba.paw.services.reservation;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.services.user.UserService;

@ExtendWith(MockitoExtension.class)
class ReservationSweepRowProcessorTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-01-15T15:00:00Z"), ZoneOffset.UTC);

    private static final long OWNER_ID = 100L;

    @Mock
    private ReservationService reservationService;

    @Mock
    private UserService userService;

    private ReservationSweepRowProcessor rowProcessor;

    @BeforeEach
    void setUp() {
        rowProcessor = new ReservationSweepRowProcessor(reservationService, userService, CLOCK);
    }

    @Test
    void testBlockOwnerForRefundOverdueBlocksAnOwnerWhoStillOwesAReceipt() {
        // 1.Arrange
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(owner));
        Mockito.when(reservationService.countOverdueRefundProofsForOwner(OWNER_ID, OffsetDateTime.now(CLOCK))).thenReturn(1L);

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
        Mockito.when(reservationService.countOverdueRefundProofsForOwner(OWNER_ID, OffsetDateTime.now(CLOCK))).thenReturn(0L);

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

    @Test
    void testUnblockOwnerIfNoOverdueRefundProofLiftsTheBlockOfAnOwnerWhoPaid() {
        // 1.Arrange
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(owner));
        Mockito.when(reservationService.countOverdueRefundProofsForOwner(OWNER_ID, now)).thenReturn(0L);
        Mockito.when(userService.unblockUserIfBlockedFor(OWNER_ID, UserBlockReason.REFUND_OVERDUE)).thenReturn(true);

        // 2.Act
        final boolean unblocked = rowProcessor.unblockOwnerIfNoOverdueRefundProof(OWNER_ID, now);

        // 3.Assert
        Assertions.assertTrue(unblocked);
    }

    @Test
    void testUnblockOwnerIfNoOverdueRefundProofKeepsAnOwnerWhoOwesAnotherReceipt() {
        // 1.Arrange — a second refund became overdue since the owner was listed
        final OffsetDateTime now = OffsetDateTime.parse("2026-06-01T12:00:00Z");
        final User owner = User.identities(OWNER_ID, "o@test.com", "O", "Owner");
        Mockito.when(userService.getUserByIdForUpdate(OWNER_ID)).thenReturn(Optional.of(owner));
        Mockito.when(reservationService.countOverdueRefundProofsForOwner(OWNER_ID, now)).thenReturn(1L);

        // 2.Act
        final boolean unblocked = rowProcessor.unblockOwnerIfNoOverdueRefundProof(OWNER_ID, now);

        // 3.Assert
        Assertions.assertFalse(unblocked);
    }
}
