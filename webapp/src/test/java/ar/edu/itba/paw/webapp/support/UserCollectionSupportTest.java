package ar.edu.itba.paw.webapp.support;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import javax.ws.rs.core.Response;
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

/** {@code GET /users?email=}: the admin lookup answers 204 when no live account has the address. */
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

    private UserCollectionSupport support;

    @BeforeEach
    void setUp() {
        final UserResourceAccess access = new UserResourceAccess(reservationService, userService);
        final UserRepresentationSupport representation =
                new UserRepresentationSupport(userService, reviewService, reservationService, access);
        support = new UserCollectionSupport(userService, null, null, null, null, null, representation);
    }

    @Test
    void testEmailLookupOfAnUnknownAddressAnswersNoContent() {
        // 1.Arrange
        Mockito.when(userService.findByEmail(EMAIL)).thenReturn(Optional.empty());

        // 2.Act
        final Response response = support.list(null, null, null, null, EMAIL, uriInfo);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testEmailLookupSkipsADeletedAccount() {
        // 1.Arrange — its placeholder address is nobody's email.
        final User deleted = User.identities(USER_ID, EMAIL, "Ada", "Lovelace");
        deleted.anonymize(OffsetDateTime.of(2026, 12, 18, 12, 0, 0, 0, ZoneOffset.UTC), "unusable-hash");
        Mockito.when(userService.findByEmail(deleted.getEmail())).thenReturn(Optional.of(deleted));

        // 2.Act
        final Response response = support.list(null, null, null, null, deleted.getEmail(), uriInfo);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }
}
