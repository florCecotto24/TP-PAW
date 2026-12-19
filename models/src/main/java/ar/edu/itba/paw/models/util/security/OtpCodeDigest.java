package ar.edu.itba.paw.models.util.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * Digests short-lived OTP codes for at-rest storage. The plaintext code is mailed to the user; only the
 * row's random salt and the HMAC-SHA256 of salt and code are persisted. The key is a pepper that lives in the
 * server configuration, so a DB leak alone does not allow guessing the codes offline.
 */
public final class OtpCodeDigest {

    private static final String ALGORITHM = "HmacSHA256";
    private static final int SALT_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey pepper;

    public OtpCodeDigest(final byte[] pepper) {
        this.pepper = new SecretKeySpec(pepper, ALGORITHM);
    }

    public String newSalt() {
        final byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return HexFormat.of().formatHex(salt);
    }

    public String digest(final String salt, final String code) {
        try {
            final Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(pepper);
            mac.update(salt.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(code.trim().getBytes(StandardCharsets.UTF_8)));
        } catch (final GeneralSecurityException e) {
            throw new IllegalStateException(ALGORITHM + " must be available to digest OTP codes", e);
        }
    }

    public boolean matches(final String code, final String salt, final String storedDigest) {
        if (code == null || code.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                digest(salt, code).getBytes(StandardCharsets.UTF_8),
                storedDigest.getBytes(StandardCharsets.UTF_8));
    }
}
