package ar.edu.itba.paw.webapp.config.properties;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/** Startup rule for the server secrets: a blank or weak one is accepted only in the local/test profiles. */
public final class ConfiguredSecret {

    public static final int MIN_BYTES = 32;

    private static final Logger LOGGER = LoggerFactory.getLogger(ConfiguredSecret.class);
    private static final String PLACEHOLDER_MARKER = "change-me";

    private ConfiguredSecret() {
    }

    /** Empty only when the value is blank in the local/test profiles: the caller must use a random one. */
    public static Optional<String> resolve(
            final String propertyName, final String value, final Environment environment) {
        final boolean relaxed = environment != null && environment.acceptsProfiles(Profiles.of("local", "test"));
        final String weakness = weaknessOf(value);
        if (weakness != null) {
            if (!relaxed) {
                throw new IllegalStateException(propertyName + " " + weakness
                        + "; refusing to start outside the local/test profiles.");
            }
            LOGGER.atWarn()
                    .addArgument(propertyName)
                    .addArgument(weakness)
                    .log("{} {} — accepted only in the local/test profiles");
        }
        return Optional.ofNullable(value).filter(secret -> !secret.isBlank());
    }

    private static String weaknessOf(final String secret) {
        if (secret == null || secret.isBlank()) {
            return "is blank (a random one lasts until the next restart)";
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_BYTES) {
            return "is shorter than " + MIN_BYTES + " bytes";
        }
        if (secret.toLowerCase(Locale.ROOT).contains(PLACEHOLDER_MARKER)) {
            return "is still a placeholder (contains \"" + PLACEHOLDER_MARKER + "\")";
        }
        return null;
    }
}
