package ar.edu.itba.paw.webapp.validation.reservation;

import javax.validation.ConstraintValidatorContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import ar.edu.itba.paw.webapp.form.reservation.ReservationCreateForm;

class ReservationAvailabilityMatchesCarValidatorTest {

    private final ReservationAvailabilityMatchesCarValidator validator =
            new ReservationAvailabilityMatchesCarValidator();

    private boolean valid(final String carUri, final String availabilityUri) {
        final ReservationCreateForm form = new ReservationCreateForm();
        form.setCarUri(carUri);
        form.setAvailabilityUri(availabilityUri);
        final ConstraintValidatorContext context = Mockito.mock(ConstraintValidatorContext.class,
                Mockito.RETURNS_DEEP_STUBS);
        return validator.isValid(form, context);
    }

    @Test
    void testAcceptsAnAvailabilityOfTheSameCar() {
        // 1.Arrange / 2.Act
        final boolean valid = valid("/api/cars/4", "/api/cars/4/availabilities/9");

        // 3.Assert
        Assertions.assertTrue(valid);
    }

    @Test
    void testRejectsAnAvailabilityOfAnotherCar() {
        // 1.Arrange / 2.Act
        final boolean valid = valid("/api/cars/4", "/api/cars/5/availabilities/9");

        // 3.Assert
        Assertions.assertFalse(valid);
    }

    @Test
    void testLeavesAMalformedAvailabilityUriToTheResource() {
        // 1.Arrange / 2.Act
        final boolean valid = valid("/api/cars/4", "/api/cars/4");

        // 3.Assert
        Assertions.assertTrue(valid);
    }
}
