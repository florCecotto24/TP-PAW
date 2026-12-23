package ar.edu.itba.paw.webapp.config.properties;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

import org.springframework.core.env.Environment;

import ar.edu.itba.paw.models.util.security.OtpCodeDigest;

/** Bound view of {@code app.security.otp.*}: the pepper that keys the digest of the mailed OTP codes. */
public record AppSecurityOtpProperties(String pepper) {

    private static final String PEPPER_PROPERTY = "app.security.otp.pepper";

    public static AppSecurityOtpProperties fromEnvironment(final Environment environment) {
        return new AppSecurityOtpProperties(environment.getProperty(PEPPER_PROPERTY, ""));
    }

    /** The generated one would print the pepper. */
    @Override
    public String toString() {
        return "AppSecurityOtpProperties[]";
    }

    public OtpCodeDigest toOtpCodeDigest(final Environment environment) {
        return new OtpCodeDigest(ConfiguredSecret.resolve(PEPPER_PROPERTY, pepper, environment)
                .map(configured -> configured.getBytes(StandardCharsets.UTF_8))
                .orElseGet(AppSecurityOtpProperties::randomPepper));
    }

    private static byte[] randomPepper() {
        final byte[] random = new byte[ConfiguredSecret.MIN_BYTES];
        new SecureRandom().nextBytes(random);
        return random;
    }
}
