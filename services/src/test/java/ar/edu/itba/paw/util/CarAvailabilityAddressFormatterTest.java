package ar.edu.itba.paw.util;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.services.location.LocationService;

@ExtendWith(MockitoExtension.class)
public class CarAvailabilityAddressFormatterTest {

    @Mock
    private LocationService locationService;

    @InjectMocks
    private CarAvailabilityAddressFormatterImpl carAvailabilityAddressFormatter;

    private static CarAvailability.Builder baseAvailability() {
        final Car carRef = Mockito.mock(Car.class);
        return CarAvailability.builder()
                .id(1L)
                .car(carRef)
                .startInclusive(LocalDate.of(2026, 1, 1))
                .endInclusive(LocalDate.of(2026, 1, 31))
                .checkInTime(LocalTime.of(9, 0))
                .checkOutTime(LocalTime.of(18, 0))
                .kind(CarAvailability.Kind.OFFERED);
    }

    @Test
    public void testFormatPublicPickupLocationJoinsStreetAndNeighborhoodName() {
        // 1.Arrange
        final CarAvailability availability = baseAvailability()
                .startPointStreet("  Corrientes  ")
                .neighborhood(new Neighborhood(9L, ""))
                .build();
        Mockito.when(locationService.findNeighborhoodById(9L))
                .thenReturn(Optional.of(new Neighborhood(9L, "Palermo")));

        // 2.Act / 3.Assert
        Assertions.assertEquals("Corrientes, Palermo", carAvailabilityAddressFormatter.formatPublicPickupLocation(availability));
    }

    @Test
    public void testFormatPublicPickupLocationWhenNeighborhoodMissingReturnsStreetOnly() {
        // 1.Arrange
        final CarAvailability availability = baseAvailability()
                .startPointStreet("Solo")
                .neighborhood(new Neighborhood(99L, ""))
                .build();
        Mockito.when(locationService.findNeighborhoodById(99L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertEquals("Solo", carAvailabilityAddressFormatter.formatPublicPickupLocation(availability));
    }

    @Test
    public void testFormatOwnerReservationHandoverSummaryShowsTheDoorNumberAndTheNeighborhood() {
        // 1.Arrange
        final CarAvailability availability = baseAvailability()
                .startPointStreet("X")
                .startPointNumber("123")
                .neighborhood(new Neighborhood(1L, ""))
                .build();
        Mockito.when(locationService.findNeighborhoodById(1L))
                .thenReturn(Optional.of(new Neighborhood(1L, "N")));

        // 2.Act / 3.Assert
        Assertions.assertEquals("X 123, N", carAvailabilityAddressFormatter.formatOwnerReservationHandoverSummary(availability));
    }

    @Test
    public void testFormatRiderReservationHandoverSummaryWithoutReceiptHidesTheDoorNumber() {
        // 1. Arrange
        final CarAvailability availability = baseAvailability().startPointStreet("X").startPointNumber("123").build();
        final Reservation reservation = Mockito.mock(Reservation.class);
        Mockito.when(reservation.getPaymentReceiptFileId()).thenReturn(Optional.empty());

        // 2. Act
        final String result =
                carAvailabilityAddressFormatter.formatRiderReservationHandoverSummary(availability, reservation);

        // 3. Assert
        Assertions.assertEquals("X", result);
    }

    @Test
    public void testFormatRiderReservationHandoverSummaryWithReceiptShowsTheDoorNumber() {
        // 1. Arrange
        final CarAvailability availability = baseAvailability().startPointStreet("X").startPointNumber("123").build();
        final Reservation reservation = Mockito.mock(Reservation.class);
        Mockito.when(reservation.getPaymentReceiptFileId()).thenReturn(Optional.of(1L));

        // 2. Act
        final String result =
                carAvailabilityAddressFormatter.formatRiderReservationHandoverSummary(availability, reservation);

        // 3. Assert
        Assertions.assertEquals("X 123", result);
    }
}
