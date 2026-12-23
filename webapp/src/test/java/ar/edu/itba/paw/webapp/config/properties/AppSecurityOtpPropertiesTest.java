package ar.edu.itba.paw.webapp.config.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

import ar.edu.itba.paw.models.util.security.OtpCodeDigest;

class AppSecurityOtpPropertiesTest {

    private static final String SALT = "0123456789abcdef0123456789abcdef";
    private static final String CODE = "123456";
    private static final String WEAK_PEPPER = "change-me";

    private static OtpCodeDigest digestWith(final String pepper, final String... profiles) {
        final MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profiles);
        if (pepper != null) {
            environment.setProperty("app.security.otp.pepper", pepper);
        }
        return AppSecurityOtpProperties.fromEnvironment(environment).toOtpCodeDigest(environment);
    }

    @Test
    void testDeployedProfileRejectsAMissingPepper() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(IllegalStateException.class, () -> digestWith(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "only-31-bytes-long-otp-pepper-x", "Please-CHANGE-ME-to-a-long-random-secret-value"})
    void testDeployedProfileRejectsAWeakPepper(final String pepper) {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(IllegalStateException.class, () -> digestWith(pepper, "deployed"));
    }

    @Test
    void testDeployedProfileDigestsWithTheConfiguredPepper() {
        // 1.Arrange
        final String pepper = "x".repeat(ConfiguredSecret.MIN_BYTES);

        // 2.Act
        final String digest = digestWith(pepper, "deployed").digest(SALT, CODE);

        // 3.Assert
        assertEquals(new OtpCodeDigest(pepper.getBytes(StandardCharsets.UTF_8)).digest(SALT, CODE), digest);
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "test"})
    void testLocalAndTestProfilesAcceptAWeakPepper(final String profile) {
        // 1.Arrange / 2.Act
        final String digest = digestWith(WEAK_PEPPER, profile).digest(SALT, CODE);

        // 3.Assert
        assertEquals(new OtpCodeDigest(WEAK_PEPPER.getBytes(StandardCharsets.UTF_8)).digest(SALT, CODE), digest);
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "test"})
    void testLocalAndTestProfilesReplaceAMissingPepperWithARandomOne(final String profile) {
        // 1.Arrange
        final OtpCodeDigest first = digestWith(null, profile);

        // 2.Act
        final String digest = first.digest(SALT, CODE);

        // 3.Assert
        assertTrue(first.matches(CODE, SALT, digest));
        assertNotEquals(digestWith(null, profile).digest(SALT, CODE), digest);
    }

    @Test
    void testToStringLeavesThePepperOut() {
        // 1.Arrange
        final AppSecurityOtpProperties properties = new AppSecurityOtpProperties(SALT);

        // 2.Act
        final String text = properties.toString();

        // 3.Assert
        assertFalse(text.contains(SALT));
    }
}
