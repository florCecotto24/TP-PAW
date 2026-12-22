package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.Locale;

import javax.ws.rs.core.Response;

/** The answer to a binary upload and the file name a stored file is served with. */
public final class BinaryContentResponses {

    private BinaryContentResponses() {
    }

    /**
     * The answer to a binary {@code PUT}, which stores or replaces the file at its own URI: {@code 201} with
     * {@code Location} when it created it, {@code 204} when it replaced one. The service says which.
     */
    public static Response stored(final boolean created, final URI location) {
        return created ? Response.created(location).build() : Response.noContent().build();
    }

    /**
     * The name to serve a stored file with when it was uploaded without one: {@code baseName} plus the extension of
     * its content type, or {@code document} with no base name.
     */
    public static String fallbackFileName(final String baseName, final String contentType) {
        if (baseName == null || baseName.isBlank()) {
            return "document";
        }
        if (baseName.contains(".")) {
            return baseName;
        }
        if (contentType == null || contentType.isBlank()) {
            return baseName;
        }
        final String lower = contentType.toLowerCase(Locale.ROOT);
        if (lower.contains("pdf")) {
            return baseName + ".pdf";
        }
        if (lower.startsWith("image/")) {
            final String sub = lower.substring("image/".length()).split(";")[0].trim();
            if ("jpeg".equals(sub)) {
                return baseName + ".jpg";
            }
            if (!sub.isBlank()) {
                return baseName + "." + sub;
            }
        }
        return baseName;
    }
}
