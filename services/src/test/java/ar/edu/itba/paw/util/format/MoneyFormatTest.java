package ar.edu.itba.paw.util.format;

import java.math.BigDecimal;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.policy.MoneyFormatPolicy;

class MoneyFormatTest {

    @Test
    void testFormatNullAmountReturnsEmptyString() {
        // 1.Arrange
        final MoneyFormat formatter = new MoneyFormat(
                MoneyFormatPolicy.fromValidatedConfiguration("ARS", "es-AR", 2, 2));

        // 2.Act
        final String s = formatter.format(null);

        // 3.Assert
        Assertions.assertEquals("", s);
    }

    @Test
    void testFormatRendersConfiguredCurrencyAndGrouping() {
        // 1.Arrange
        final MoneyFormat formatter = new MoneyFormat(
                MoneyFormatPolicy.fromValidatedConfiguration("ARS", "es-AR", 2, 2));

        // 2.Act
        final String s = formatter.format(new BigDecimal("1234.50"));

        // 3.Assert
        Assertions.assertTrue(s.contains("1.234,50"), "expected es-AR grouping, got: " + s);
    }

    @Test
    void testGetCurrencyCodeReturnsConfiguredCode() {
        // 1.Arrange
        final MoneyFormat formatter = new MoneyFormat(
                MoneyFormatPolicy.fromValidatedConfiguration("USD", "en-US", 2, 2));

        // 2.Act
        final String code = formatter.getCurrencyCode();

        // 3.Assert
        Assertions.assertEquals("USD", code);
    }

    @Test
    void testFormatWithDifferentCurrencyAndLocaleHonoursPolicy() {
        // 1.Arrange
        final MoneyFormat formatter = new MoneyFormat(
                MoneyFormatPolicy.fromValidatedConfiguration("USD", "en-US", 2, 2));

        // 2.Act
        final String s = formatter.format(new BigDecimal("1500"));

        // 3.Assert
        Assertions.assertTrue(s.contains("1,500.00"), "expected en-US grouping, got: " + s);
    }
}
