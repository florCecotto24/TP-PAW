package ar.edu.itba.paw.webapp.support;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.review.ReviewService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.UserDto;

/** {@code GET /users}: the public representation only answers {@code ?email=}. */
@ExtendWith(MockitoExtension.class)
class UserCollectionSupportTest {

    private static final long USER_ID = 21L;
    private static final String EMAIL = "ada@example.com";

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

    private UserCollectionSupport support;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        final UserResourceAccess access = new UserResourceAccess(reservationService, userService);
        final UserRepresentationSupport representation =
                new UserRepresentationSupport(userService, reviewService, reservationService, access);
        support = new UserCollectionSupport(userService, null, null, null, representation, access);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testEmailLookupAnswersTheAccountAsAOneItemList() {
        // 1.Arrange
        arrangeAccept(VndMediaType.USER_V1_JSON);
        Mockito.when(userService.findByEmail(EMAIL))
                .thenReturn(Optional.of(User.identities(USER_ID, EMAIL, "Ada", "Lovelace")));
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));

        // 2.Act
        final Response response = support.list(null, null, null, null, EMAIL, uriInfo, headers);

        // 3.Assert
        @SuppressWarnings("unchecked")
        final List<UserDto> users = (List<UserDto>) response.getEntity();
        Assertions.assertEquals(
                List.of("http://localhost/paw-2026a-08/api/users/" + USER_ID),
                users.stream().map(user -> user.getLinks().get("self")).toList());
    }

    @Test
    void testEmailLookupOfAnUnknownAddressAnswersNoContent() {
        // 1.Arrange
        arrangeAccept(VndMediaType.USER_V1_JSON);
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.empty());

        // 2.Act
        final Response response = support.list(null, null, null, null, EMAIL, uriInfo, headers);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testEmailLookupSkipsADeletedAccount() {
        // 1.Arrange — its placeholder address is nobody's email.
        arrangeAccept(VndMediaType.USER_V1_JSON);
        final User deleted = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.findByEmail(deleted.getEmail())).thenReturn(Optional.of(deleted));

        // 2.Act
        final Response response = support.list(null, null, null, null, deleted.getEmail(), uriInfo, headers);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testPublicListWithoutEmailIsDenied() {
        // 1.Arrange
        arrangeAccept(VndMediaType.USER_V1_JSON);

        // 2.Act / 3.Assert
        Assertions.assertThrows(AccessDeniedException.class,
                () -> support.list(null, null, null, null, null, uriInfo, headers));
    }

    @Test
    void testPrivateListIsDeniedToANonAdmin() {
        // 1.Arrange
        arrangeAccept(VndMediaType.USER_PRIVATE_V1_JSON);

        // 2.Act / 3.Assert
        Assertions.assertThrows(AccessDeniedException.class,
                () -> support.list(null, null, null, null, EMAIL, uriInfo, headers));
    }

    private void arrangeAccept(final String mediaType) {
        Mockito.when(headers.getAcceptableMediaTypes()).thenReturn(List.of(MediaType.valueOf(mediaType)));
    }
}
