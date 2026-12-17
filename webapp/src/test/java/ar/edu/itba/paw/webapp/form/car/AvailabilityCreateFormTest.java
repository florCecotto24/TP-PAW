package ar.edu.itba.paw.webapp.form.car;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.models.domain.user.User;

class AvailabilityCreateFormTest {

    private static CarAvailability current() {
        final Car car = Car.builder()
                .id(7L)
                .owner(User.identities(3L, "owner@test.com", "Owner", "User"))
                .plate("AAA000")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        return CarAvailability.builder()
                .id(9L)
                .car(car)
                .startInclusive(LocalDate.of(2026, 9, 1))
                .endInclusive(LocalDate.of(2026, 9, 10))
                .dayPrice(new BigDecimal("100.00"))
                .startPointStreet("Belgrano")
                .checkInTime(LocalTime.of(10, 0))
                .checkOutTime(LocalTime.of(18, 0))
                .build();
    }

    @Test
    void testFillMissingFromKeepsTheFieldsThatWereSent() {
        // 1.Arrange
        final AvailabilityCreateForm patch = new AvailabilityCreateForm();
        patch.setDayPrice(new BigDecimal("130.00"));

        // 2.Act
        patch.fillMissingFrom(current(), null);

        // 3.Assert
        Assertions.assertEquals(new BigDecimal("130.00"), patch.getDayPrice());
    }

    @Test
    void testFillMissingFromCompletesAbsentFieldsWithTheCurrentValues() {
        // 1.Arrange
        final AvailabilityCreateForm patch = new AvailabilityCreateForm();
        patch.setDayPrice(new BigDecimal("130.00"));

        // 2.Act
        patch.fillMissingFrom(current(), null);

        // 3.Assert
        Assertions.assertEquals(LocalDate.of(2026, 9, 1), patch.getStartDate());
        Assertions.assertEquals(LocalTime.of(18, 0), patch.getCheckOutTime());
    }

    @Test
    void testApplyCreateDefaultsSetsTheDefaultCheckInTime() {
        // 1.Arrange
        final AvailabilityCreateForm create = new AvailabilityCreateForm();

        // 2.Act
        create.applyCreateDefaults();

        // 3.Assert
        Assertions.assertEquals(CarAvailability.DEFAULT_CHECK_IN_TIME, create.getCheckInTime());
    }
}
