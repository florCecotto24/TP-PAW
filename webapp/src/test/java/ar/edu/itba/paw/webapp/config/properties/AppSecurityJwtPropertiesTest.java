package ar.edu.itba.paw.webapp.config.properties;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class AppSecurityJwtPropertiesTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    @Test
    void testToStringLeavesTheSigningSecretOut() {
        // 1.Arrange
        final AppSecurityJwtProperties properties = new AppSecurityJwtProperties(SECRET, "ryden", 15, 30);

        // 2.Act
        final String text = properties.toString();

        // 3.Assert
        assertFalse(text.contains(SECRET));
    }
}
