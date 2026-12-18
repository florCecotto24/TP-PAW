package ar.edu.itba.paw.models.util.security;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OtpCodeDigestTest {

    private static final String CODE = "123456";
    private static final String SALT = "0123456789abcdef0123456789abcdef";
    private static final String OTHER_SALT = "fedcba9876543210fedcba9876543210";

    private final OtpCodeDigest otpCodeDigest = withPepper("first-unit-test-otp-pepper-32-bytes");

    private static OtpCodeDigest withPepper(final String pepper) {
        return new OtpCodeDigest(pepper.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void testDigestIsTheSameForTheSamePepperAndSalt() {
        // 2.Act
        final String digest = withPepper("first-unit-test-otp-pepper-32-bytes").digest(SALT, " 123456 ");

        // 3.Assert
        Assertions.assertEquals(otpCodeDigest.digest(SALT, CODE), digest);
    }

    @Test
    void testDigestIsTheHmacOfTheSaltAndTheCode() {
        // 2.Act
        final String digest = otpCodeDigest.digest(SALT, CODE);

        // 3.Assert — computed apart: printf '%s' "$SALT$CODE" | openssl dgst -sha256 -hmac "$PEPPER"
        Assertions.assertEquals("3848eb5b964fb77e291f12b063d0a31e41e45321441c1334e769cdb386daca47", digest);
    }

    @Test
    void testDigestChangesWithTheSalt() {
        // 2.Act / 3.Assert
        Assertions.assertNotEquals(otpCodeDigest.digest(SALT, CODE), otpCodeDigest.digest(OTHER_SALT, CODE));
    }

    @Test
    void testDigestChangesWithThePepper() {
        // 2.Act / 3.Assert
        Assertions.assertNotEquals(
                otpCodeDigest.digest(SALT, CODE),
                withPepper("second-unit-test-otp-pepper-32-bytes").digest(SALT, CODE));
    }

    @Test
    void testDigestDoesNotContainTheCode() {
        // 2.Act / 3.Assert
        Assertions.assertFalse(otpCodeDigest.digest(SALT, CODE).contains(CODE));
    }

    @Test
    void testNewSaltIsARandom128BitHexValue() {
        // 2.Act
        final String salt = otpCodeDigest.newSalt();

        // 3.Assert
        Assertions.assertTrue(salt.matches("[0-9a-f]{32}"));
        Assertions.assertNotEquals(salt, otpCodeDigest.newSalt());
    }

    @Test
    void testMatchesAcceptsTheCodeOfTheRow() {
        // 2.Act / 3.Assert
        Assertions.assertTrue(otpCodeDigest.matches(CODE, SALT, otpCodeDigest.digest(SALT, CODE)));
    }

    @Test
    void testMatchesRejectsAnotherCode() {
        // 2.Act / 3.Assert
        Assertions.assertFalse(otpCodeDigest.matches("654321", SALT, otpCodeDigest.digest(SALT, CODE)));
    }

    @Test
    void testMatchesRejectsANullCode() {
        // 2.Act / 3.Assert
        Assertions.assertFalse(otpCodeDigest.matches(null, SALT, otpCodeDigest.digest(SALT, CODE)));
    }

    @Test
    void testMatchesRejectsABlankCode() {
        // 2.Act / 3.Assert
        Assertions.assertFalse(otpCodeDigest.matches("  ", SALT, otpCodeDigest.digest(SALT, "")));
    }
}
