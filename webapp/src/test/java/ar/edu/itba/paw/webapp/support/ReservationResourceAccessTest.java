package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/**
 * Who may see a reservation: its participants and the admin. Anyone else is denied (403) when it exists; one
 * that does not exist passes, so the resource answers 404.
 */
@ExtendWith(MockitoExtension.class)
class ReservationResourceAccessTest {

    @Mock
    private ReservationService reservationService;

    private ReservationResourceAccess access;
    private RydenUserDetails rider;
    private RydenUserDetails owner;
    private RydenUserDetails stranger;

    @BeforeEach
    void setUp() {
        access = new ReservationResourceAccess(reservationService);
        rider = viewer(11L);
        owner = viewer(22L);
        stranger = viewer(99L);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testAnonymousCannotViewReservation() {
        // 1.Arrange / 2.Act / 3.Assert
        assertFalse(access.canViewReservation(5L, null));
    }

    @Test
    void testStrangerCannotViewReservation() {
        // 1.Arrange
        when(reservationService.findReservationReusingLoaded(5L)).thenReturn(Optional.of(reservation()));

        // 2.Act / 3.Assert
        assertFalse(access.canViewReservation(5L, stranger));
    }

    @Test
    void testAMissingReservationPassesSoTheResourceAnswersNotFound() {
        // 1.Arrange
        when(reservationService.findReservationReusingLoaded(6L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        assertTrue(access.canViewReservation(6L, stranger));
    }

    @Test
    void testRiderCanViewReservation() {
        // 1.Arrange
        when(reservationService.findReservationReusingLoaded(5L)).thenReturn(Optional.of(reservation()));

        // 2.Act / 3.Assert
        assertTrue(access.canViewReservation(5L, rider));
    }

    @Test
    void testTheRiderOfAReservationIsItsRider() {
        // 1.Arrange
        when(reservationService.findReservationReusingLoaded(5L)).thenReturn(Optional.of(reservation()));

        // 2.Act / 3.Assert
        assertTrue(access.isRider(5L, rider));
    }

    @Test
    void testOwnerCanViewReservation() {
        // 1.Arrange
        when(reservationService.findReservationReusingLoaded(5L)).thenReturn(Optional.of(reservation()));

        // 2.Act / 3.Assert
        assertTrue(access.canViewReservation(5L, owner));
    }

    @Test
    void testTheOwnerOfTheCarIsTheOwnerOfTheReservation() {
        // 1.Arrange
        when(reservationService.findReservationReusingLoaded(5L)).thenReturn(Optional.of(reservation()));

        // 2.Act / 3.Assert
        assertTrue(access.isOwner(5L, owner));
    }

    @Test
    void testTheOwnerOfTheCarIsNotTheRider() {
        // 1.Arrange
        when(reservationService.findReservationReusingLoaded(5L)).thenReturn(Optional.of(reservation()));

        // 2.Act / 3.Assert
        assertFalse(access.isRider(5L, owner));
    }

    @Test
    void testTheRiderIsNotTheOwnerOfTheCar() {
        // 1.Arrange
        when(reservationService.findReservationReusingLoaded(5L)).thenReturn(Optional.of(reservation()));

        // 2.Act / 3.Assert
        assertFalse(access.isOwner(5L, rider));
    }

    @Test
    void testAdminCanViewAnyReservation() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(
                new TestingAuthenticationToken(
                        "admin@example.com",
                        "x",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        // 2.Act / 3.Assert
        assertTrue(access.canViewReservation(5L, stranger));
    }

    @ParameterizedTest
    @CsvSource({
            "/users/11, , 11, true",
            ", /users/22, 22, true",
            "/users/11, , 99, false",
            ", /users/22, , false"})
    void testAUserListsTheirOwnReservationsButNotSomeoneElses(
            final String riderFilter, final String ownerFilter, final Long viewerId, final boolean allowed) {
        // 1.Arrange
        final RydenUserDetails listViewer = viewerId == null ? null : viewer(viewerId);

        // 2.Act
        final boolean canList = access.canListReservations(riderFilter, ownerFilter, listViewer);

        // 3.Assert
        assertEquals(allowed, canList);
    }

    @Test
    void testEveryReservationIsNotForAUser() {
        // 1.Arrange / 2.Act / 3.Assert — no rider nor owner filter
        assertFalse(access.canListReservations(null, null, rider));
    }

    @Test
    void testEveryReservationIsForAnAdmin() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(
                "admin@example.com", "x", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        // 2.Act / 3.Assert
        assertTrue(access.canListReservations(null, null, stranger));
    }

    /** The reservation of {@code rider} for the car of {@code owner}. */
    private static Reservation reservation() {
        final OffsetDateTime start = OffsetDateTime.parse("2026-04-01T10:00:00Z");
        return Reservation.builder()
                .id(5L)
                .rider(User.identities(11L, "r@example.com", "R", "Rider"))
                .car(Car.builder()
                        .id(40L).owner(User.identities(22L, "o@example.com", "O", "Owner")).plate("AB123CD")
                        .powertrain(Car.Powertrain.GASOLINE).transmission(Car.Transmission.MANUAL).build())
                .startDate(start).endDate(start.plusDays(2)).status(Reservation.Status.ACCEPTED)
                .createdAt(start).updatedAt(start).totalPrice(BigDecimal.TEN)
                .build();
    }

    private static RydenUserDetails viewer(final long userId) {
        return RydenUserDetails.builder().userId(userId).email("u@example.com").authorities(List.of()).build();
    }
}
