package ar.edu.itba.paw.policy;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Single source of truth for the length / shape / lifetime of numeric verification codes
 * (email verify, forgot password). Length comes from {@code app.validation.verification-code-length};
 * TTL from {@code app.validation.otp-code-ttl-minutes}. The digits-only regex is derived from length
 * so the {@link Pattern} and the form validator never drift apart.
 */
public final class VerificationCodePolicy {

    /** The generator draws an {@code int} below 10^length, which overflows past 9 digits. */
    private static final int MAX_CODE_LENGTH = 9;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final int codeLength;
    private final Pattern codePattern;
    private final Duration codeTtl;

    public static VerificationCodePolicy fromValidatedConfiguration(final int codeLength, final int ttlMinutes) {
        if (codeLength < 1) {
            throw new IllegalArgumentException(
                    "app.validation.verification-code-length must be >= 1, got " + codeLength);
        }
        if (codeLength > MAX_CODE_LENGTH) {
            throw new IllegalArgumentException(
                    "app.validation.verification-code-length must be <= " + MAX_CODE_LENGTH + ", got " + codeLength);
        }
        if (ttlMinutes < 1) {
            throw new IllegalArgumentException(
                    "app.validation.otp-code-ttl-minutes must be >= 1, got " + ttlMinutes);
        }
        return new VerificationCodePolicy(
                codeLength,
                Pattern.compile("[0-9]{" + codeLength + "}"),
                Duration.ofMinutes(ttlMinutes));
    }

    private VerificationCodePolicy(final int codeLength, final Pattern codePattern, final Duration codeTtl) {
        this.codeLength = codeLength;
        this.codePattern = codePattern;
        this.codeTtl = codeTtl;
    }

    public int getCodeLength() {
        return codeLength;
    }

    public Pattern getCodePattern() {
        return codePattern;
    }

    public Duration getCodeTtl() {
        return codeTtl;
    }

    public String getCodePatternString() {
        return codePattern.pattern();
    }

    /** A new random code of {@link #getCodeLength()} digits, leading zeros included. */
    public String newCode() {
        return String.format("%0" + codeLength + "d", RANDOM.nextInt((int) Math.pow(10, codeLength)));
    }
}
