package ar.edu.itba.paw.models.domain.user;

import java.util.Locale;

/** Profile verification document kind. */
public enum UserDocumentType {
    LICENSE,
    IDENTITY;

    /** Lower-case name used as the last segment of the document's URN ({@code license}, {@code identity}). */
    public String pathValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Parses the path segment, exactly as {@link #pathValue()} writes it: each document has one URN. Jersey calls it
     * to convert the param; any other value throws {@link IllegalArgumentException}, which Jersey answers with a
     * 404: there is no such document.
     */
    public static UserDocumentType fromString(final String value) {
        for (final UserDocumentType type : values()) {
            if (type.pathValue().equals(value)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown document type: " + value);
    }
}
