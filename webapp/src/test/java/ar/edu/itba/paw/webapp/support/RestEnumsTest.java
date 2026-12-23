package ar.edu.itba.paw.webapp.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.webapp.exception.UnknownEnumValueException;

class RestEnumsTest {

    @Test
    void testParseTypeReadsAnyCase() {
        // 1.Arrange / 2.Act
        final Car.Type type = CarRestEnums.parseType(" Suv ");

        // 3.Assert
        assertEquals(Car.Type.SUV, type);
    }

    @Test
    void testParseTypeRejectsAnUnknownCategory() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(UnknownEnumValueException.class, () -> CarRestEnums.parseType("spaceship"));
    }

    @Test
    void testParsePowertrainRejectsAnUnknownPowertrain() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(UnknownEnumValueException.class, () -> CarRestEnums.parsePowertrain("steam"));
    }

    @Test
    void testParseTransmissionRejectsAnUnknownTransmission() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(UnknownEnumValueException.class, () -> CarRestEnums.parseTransmission("pedals"));
    }

    @Test
    void testParseStatusRejectsAnUnknownCarStatus() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(UnknownEnumValueException.class, () -> CarRestEnums.parseStatus("sold"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"lost", " "})
    void testParseStatusRejectsAReservationStatusOutsideTheEnum(final String raw) {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(UnknownEnumValueException.class, () -> ReservationRestEnums.parseStatus(raw));
    }

    @Test
    void testParseStatusReadsASnakeCaseReservationStatus() {
        // 1.Arrange / 2.Act
        final Reservation.Status status = ReservationRestEnums.parseStatus("cancelled_by_rider");

        // 3.Assert
        assertEquals(Reservation.Status.CANCELLED_BY_RIDER, status);
    }
}
