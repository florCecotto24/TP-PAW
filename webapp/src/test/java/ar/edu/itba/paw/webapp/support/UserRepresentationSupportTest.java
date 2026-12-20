package ar.edu.itba.paw.webapp.support;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.review.ReviewService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.LinkRelations;
import ar.edu.itba.paw.webapp.dto.rest.UserDto;
import ar.edu.itba.paw.webapp.dto.rest.UserPrivateDto;

/**
 * {@code GET /users/{id}} of a deleted account (still 200, with the anonymized public profile), and what
 * the private profile of a blocked owner tells the banner about overdue refund proofs.
 */
@ExtendWith(MockitoExtension.class)
class UserRepresentationSupportTest {

    private static final long DELETED_USER_ID = 13L;
    private static final long OWNER_ID = 7L;

    @Mock
    private UserService userService;
    @Mock
    private ReviewService reviewService;
    @Mock
    private ReservationService reservationService;
    @Mock
    private UriInfo uriInfo;
    @Mock
    private HttpHeaders headers;

    private UserRepresentationSupport support;

    @BeforeEach
    void setUp() {
        support = new UserRepresentationSupport(
                userService, reviewService, reservationService,
                new UserResourceAccess(reservationService, userService));
    }

    @Test
    void testGetDeletedUserReturnsOkWithDeletedPublicProfile() {
        // 1.Arrange
        arrangeDeletedUserRequest();

        // 2.Act
        final Response response = support.getUserResponse(DELETED_USER_ID, uriInfo, null, headers);

        // 3.Assert
        Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        Assertions.assertTrue(((UserDto) response.getEntity()).isDeleted());
    }

    @Test
    void testGetDeletedUserAnnouncesOnlySelfCarsAndReviews() {
        // 1.Arrange
        arrangeDeletedUserRequest();

        // 2.Act
        final Response response = support.getUserResponse(DELETED_USER_ID, uriInfo, null, headers);

        // 3.Assert
        Assertions.assertEquals(
                Set.of("self", "cars", "reviews"), LinkRelations.of(((UserDto) response.getEntity()).getLinks()));
    }

    @Test
    void testRefundOverdueBlockLinksTheMostOverdueReservationAndCountsThemAll() {
        // 1.Arrange
        final User owner = arrangeBlockedOwner(UserBlockReason.REFUND_OVERDUE, List.of(23L, 30L, 41L));

        // 2.Act
        final UserPrivateDto dto = support.toPrivateDto(owner, uriInfo);

        // 3.Assert
        Assertions.assertEquals(
                "http://localhost/paw-2026a-08/api/reservations/23",
                dto.getLinks().getBlockedOverdueReservation());
        Assertions.assertEquals(3, dto.getOverdueRefundProofCount());
    }

    @Test
    void testAdminBlockAnnouncesNoOverdueReservation() {
        // 1.Arrange
        final User owner = arrangeBlockedOwner(UserBlockReason.ADMIN, List.of(23L));

        // 2.Act
        final UserPrivateDto dto = support.toPrivateDto(owner, uriInfo);

        // 3.Assert
        Assertions.assertNull(dto.getLinks().getBlockedOverdueReservation());
        Assertions.assertEquals(0, dto.getOverdueRefundProofCount());
    }

    private User arrangeBlockedOwner(final UserBlockReason reason, final List<Long> overdueIds) {
        final User owner = User.identities(OWNER_ID, "owner@example.com", "Ada", "Lovelace");
        owner.block(reason);
        Mockito.when(reservationService.findOverdueRefundProofReservationIdsForOwner(OWNER_ID))
                .thenReturn(overdueIds);
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        return owner;
    }

    private void arrangeDeletedUserRequest() {
        final User deleted = User.identities(DELETED_USER_ID, "ada@example.com", "Ada", "Lovelace");
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.getUserById(DELETED_USER_ID)).thenReturn(Optional.of(deleted));
        Mockito.when(headers.getAcceptableMediaTypes())
                .thenReturn(List.of(MediaType.valueOf(VndMediaType.USER_V1_JSON)));
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
    }
}
