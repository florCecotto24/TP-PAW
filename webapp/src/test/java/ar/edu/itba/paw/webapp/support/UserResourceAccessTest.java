package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Authz predicates for user resources (401/403 intent): self vs stranger vs admin.
 * Complements {@link ar.edu.itba.paw.webapp.security.PreAuthorizeMethodSecurityTest}
 * without duplicating the CGLIB/@PreAuthorize wiring smoke.
 */
@ExtendWith(MockitoExtension.class)
class UserResourceAccessTest {

    @Mock
    private ReservationService reservationService;

    @Mock
    private UserService userService;

    @InjectMocks
    private UserResourceAccess access;

    private RydenUserDetails self;
    private RydenUserDetails stranger;

    @BeforeEach
    void setUp() {
        self = viewer(10L);
        stranger = viewer(99L);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testIsSelfForTheOwnProfile() {
        // 1.Arrange — viewer {@code self} (id 10) from {@link #setUp}

        // 2.Act
        final boolean isSelf = access.isSelf(10L, self);

        // 3.Assert
        assertTrue(isSelf);
    }

    @Test
    void testIsNotSelfForTheProfileOfAnother() {
        // 1.Arrange — viewer {@code stranger} (id 99) from {@link #setUp}

        // 2.Act
        final boolean isSelf = access.isSelf(10L, stranger);

        // 3.Assert
        assertFalse(isSelf);
    }

    @Test
    void testIsNotSelfWithoutASession() {
        // 1.Arrange / 2.Act
        final boolean isSelf = access.isSelf(10L, null);

        // 3.Assert
        assertFalse(isSelf);
    }

    @Test
    void testSelfCanAccessOwnProfile() {
        // 1.Arrange — viewer {@code self} (id 10) from {@link #setUp}

        // 2.Act
        final boolean allowed = access.isSelfOrAdmin(10L, self);

        // 3.Assert
        assertTrue(allowed);
    }

    @Test
    void testStrangerCannotAccessOtherProfile() {
        // 1.Arrange — viewer {@code stranger} (id 99) from {@link #setUp}; no admin in SecurityContext

        // 2.Act
        final boolean allowed = access.isSelfOrAdmin(10L, stranger);

        // 3.Assert
        assertFalse(allowed);
    }

    @Test
    void testAnonymousViewerIsDenied() {
        // 1.Arrange / 2.Act
        final boolean allowed = access.isSelfOrAdmin(10L, null);

        // 3.Assert
        assertFalse(allowed);
    }

    @Test
    void testContactIsVisibleToWhoeverSharesAReservation() {
        // 1.Arrange
        Mockito.when(reservationService.existsReservationBetween(99L, 10L)).thenReturn(true);

        // 2.Act
        final boolean visible = access.canViewContact(10L, stranger);

        // 3.Assert
        assertTrue(visible);
    }

    @Test
    void testContactIsHiddenWithoutAReservationInCommon() {
        // 1.Arrange
        Mockito.when(reservationService.existsReservationBetween(99L, 10L)).thenReturn(false);
        Mockito.when(userService.getUserById(10L))
                .thenReturn(Optional.of(User.identities(10L, "u@example.com", "A", "B")));

        // 2.Act
        final boolean visible = access.canViewContact(10L, stranger);

        // 3.Assert
        assertFalse(visible);
    }

    @Test
    void testAdminIsRecognizedByTheirAuthority() {
        // 1.Arrange
        signInAsAdmin();

        // 2.Act
        final boolean admin = access.isAdmin();

        // 3.Assert
        assertTrue(admin);
    }

    @Test
    void testAdminCanAccessOtherProfile() {
        // 1.Arrange
        signInAsAdmin();

        // 2.Act
        final boolean allowed = access.isSelfOrAdmin(10L, stranger);

        // 3.Assert
        assertTrue(allowed);
    }

    private static void signInAsAdmin() {
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(
                        "admin@example.com",
                        "x",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private static RydenUserDetails viewer(final long userId) {
        return RydenUserDetails.builder().userId(userId).email("u@example.com").authorities(List.of()).build();
    }
}
