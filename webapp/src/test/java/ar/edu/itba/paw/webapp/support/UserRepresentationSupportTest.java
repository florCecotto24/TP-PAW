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
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.review.ReviewService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.UserDto;

/** {@code GET /users/{id}} of a deleted account: still 200, with the anonymized public profile. */
@ExtendWith(MockitoExtension.class)
class UserRepresentationSupportTest {

    private static final long DELETED_USER_ID = 13L;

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
                userService, reviewService, reservationService, new UserResourceAccess());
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
                Set.of("self", "cars", "reviews"), ((UserDto) response.getEntity()).getLinks().keySet());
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
