package ar.edu.itba.paw.models;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.util.format.EmailNormalizer;

class EmailNormalizerTest {

    @Test
    void testNormalizeTrimsAndLowercasesUsingRootLocale() {
        // 1.Arrange
        final String email1 = "UsEr.Name+tag@Example.COM";
        final String email2 = "user.name+tag@example.com";

        // 2.Act
        final String result = EmailNormalizer.normalize(email1);
        // 3.Assert
        Assertions.assertEquals(email2, result);
    }

    @Test
    void testNormalizeThrowsWhenEmailIsNull() {
        // 1.Arrange
        final String nullEmail = null;

        // 2.Act / 3.Assert
        Assertions.assertThrows(NullPointerException.class, () -> EmailNormalizer.normalize(nullEmail));
    }
}
