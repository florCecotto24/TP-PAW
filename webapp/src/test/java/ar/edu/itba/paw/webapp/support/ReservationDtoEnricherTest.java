package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Optional;

import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.location.LocationService;
import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.webapp.dto.rest.ReservationDto;

@ExtendWith(MockitoExtension.class)
class ReservationDtoEnricherTest {

    private static final long RESERVATION_ID = 42L;
    private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2030-05-01T12:00:00Z");

    @Mock
    private ReservationAvailabilityService reservationAvailabilityService;

    @Mock
    private LocationService locationService;

    @InjectMocks
    private ReservationDtoEnricher enricher;

    @Test
    void testToDtoLeavesOutTheDoorNumberUntilThePaymentReceiptIsIn() {
        // 1.Arrange
        final Reservation reservation = reservation(null);
        servePickupAvailability(reservation.getCar());

        // 2.Act
        final ReservationDto dto = enricher.toDto(reservation, 10L, uriInfo());

        // 3.Assert
        assertNull(dto.getPickupNumber());
    }

    @Test
    void testToDtoKeepsTheStreetBeforeThePaymentReceiptIsIn() {
        // 1.Arrange
        final Reservation reservation = reservation(null);
        servePickupAvailability(reservation.getCar());

        // 2.Act
        final ReservationDto dto = enricher.toDto(reservation, 10L, uriInfo());

        // 3.Assert
        assertEquals("Av. Corrientes", dto.getPickupStreet());
    }

    @Test
    void testToDtoIncludesTheDoorNumberOnceThePaymentReceiptIsIn() {
        // 1.Arrange
        final User rider = User.identities(20L, "rider@test.com", "Rider", "Test");
        final Reservation reservation = reservation(
                StoredFile.identified(7L, rider, "receipt.pdf", "application/pdf", new byte[] {1}, CREATED_AT));
        servePickupAvailability(reservation.getCar());

        // 2.Act
        final ReservationDto dto = enricher.toDto(reservation, 10L, uriInfo());

        // 3.Assert
        assertEquals("1234", dto.getPickupNumber());
    }

    private void servePickupAvailability(final Car car) {
        final CarAvailability pickup = CarAvailability.builder()
                .id(99L).car(car)
                .startInclusive(LocalDate.of(2030, 6, 1))
                .endInclusive(LocalDate.of(2030, 6, 30))
                .dayPrice(new BigDecimal("100.00"))
                .startPointStreet("Av. Corrientes")
                .startPointNumber("1234")
                .checkInTime(LocalTime.of(10, 0))
                .checkOutTime(LocalTime.of(18, 0))
                .kind(CarAvailability.Kind.OFFERED)
                .build();
        when(reservationAvailabilityService.findEffectivePickupAvailabilityForReservation(RESERVATION_ID))
                .thenReturn(Optional.of(pickup));
    }

    private static Reservation reservation(final StoredFile paymentReceipt) {
        final User owner = User.identities(10L, "owner@test.com", "Owner", "Test");
        final User rider = User.identities(20L, "rider@test.com", "Rider", "Test");
        final Car car = Car.builder()
                .id(1L).owner(owner).plate("ABC123")
                .powertrain(Car.Powertrain.GASOLINE).transmission(Car.Transmission.MANUAL)
                .minimumRentalDays(1)
                .build();
        return Reservation.builder()
                .id(RESERVATION_ID).rider(rider).car(car)
                .status(paymentReceipt == null ? Reservation.Status.PENDING : Reservation.Status.ACCEPTED)
                .totalPrice(new BigDecimal("200.00"))
                .startDate(OffsetDateTime.parse("2030-06-01T13:00:00Z"))
                .endDate(OffsetDateTime.parse("2030-06-03T21:00:00Z"))
                .paymentReceiptFile(paymentReceipt)
                .createdAt(CREATED_AT).updatedAt(CREATED_AT)
                .build();
    }

    private static UriInfo uriInfo() {
        final UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        return uriInfo;
    }
}
