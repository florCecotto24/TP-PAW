package ar.edu.itba.paw.policy;

import java.time.Duration;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class VerificationCodePolicyTest {

    @Test
    void testFromValidatedConfigurationAcceptsNineDigits() {
        // 1.Arrange / 2.Act
        final VerificationCodePolicy policy = VerificationCodePolicy.fromValidatedConfiguration(9, 5);

        // 3.Assert
        Assertions.assertEquals(9, policy.getCodeLength());
        Assertions.assertEquals(Duration.ofMinutes(5), policy.getCodeTtl());
        Assertions.assertTrue(policy.getCodePattern().matcher("123456789").matches());
    }

    @Test
    void testFromValidatedConfigurationRejectsTenDigitsNamingTheProperty() {
        // 1.Arrange / 2.Act
        final IllegalArgumentException thrown = Assertions.assertThrows(
                IllegalArgumentException.class, () -> VerificationCodePolicy.fromValidatedConfiguration(10, 5));

        // 3.Assert
        Assertions.assertEquals(
                "app.validation.verification-code-length must be <= 9, got 10", thrown.getMessage());
    }

    @Test
    void testFromValidatedConfigurationRejectsAZeroLength() {
        // 1.Arrange / 2.Act / 3.Assert
        Assertions.assertThrows(
                IllegalArgumentException.class, () -> VerificationCodePolicy.fromValidatedConfiguration(0, 5));
    }

    @Test
    void testNewCodeHasTheConfiguredDigits() {
        // 1.Arrange
        final VerificationCodePolicy policy = VerificationCodePolicy.fromValidatedConfiguration(6, 5);

        // 2.Act
        final String code = policy.newCode();

        // 3.Assert
        Assertions.assertTrue(policy.getCodePattern().matcher(code).matches());
    }
}
