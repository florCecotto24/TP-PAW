package ar.edu.itba.paw.webapp.form.car;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.car.CarAvailability;

class AvailabilityCreateFormTest {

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
