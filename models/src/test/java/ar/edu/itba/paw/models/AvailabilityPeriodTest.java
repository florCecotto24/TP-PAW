package ar.edu.itba.paw.models;

import java.time.LocalDate;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;

class AvailabilityPeriodTest {

    @Test
    void testConstructorRejectsNullStart() {
        // 1.Arrange
        final LocalDate end = LocalDate.of(2026, 4, 10);
        // 2.Act / 3.Assert
        Assertions.assertThrows(NullPointerException.class, () -> new AvailabilityPeriod(null, end));
    }

    @Test
    void testConstructorRejectsNullEnd() {
        // 1.Arrange
        final LocalDate start = LocalDate.of(2026, 4, 1);
        // 2.Act / 3.Assert
        Assertions.assertThrows(NullPointerException.class, () -> new AvailabilityPeriod(start, null));
    }

    @Test
    void testIsValidOrderIsTrueWhenDatesAreEqual() {
        // 1.Arrange
        final LocalDate same = LocalDate.of(2026, 4, 1);
        final AvailabilityPeriod period = new AvailabilityPeriod(same, same);

        // 2.Act
        final boolean result = period.isValidOrder();

        // 3.Assert
        Assertions.assertTrue(result);
    }

    @Test
    void testIsValidOrderIsFalseWhenEndIsBeforeStart() {
        // 1.Arrange
        final AvailabilityPeriod period = new AvailabilityPeriod(
                LocalDate.of(2026, 4, 2),
                LocalDate.of(2026, 4, 1));

        // 2.Act
        final boolean result = period.isValidOrder();

        // 3.Assert
        Assertions.assertFalse(result);
    }
}
