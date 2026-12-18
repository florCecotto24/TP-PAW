package ar.edu.itba.paw.models.domain.file;

import java.util.Locale;

/**
 * Reduced sizes an uploaded image is also stored in, so small places (cards, avatars, gallery strips) do not
 * download the original (up to 20 MiB). Each one fits the image inside a square of {@link #maxDimension()}
 * pixels, keeping its proportions. The original is not a size: it is the image itself.
 */
public enum ImageSize {
    /** Cards, avatars and gallery strips. */
    THUMB(320),
    /** The main picture of a detail page. */
    MEDIUM(1024);

    private final int maxDimension;

    ImageSize(final int maxDimension) {
        this.maxDimension = maxDimension;
    }

    /** Longest side, in pixels, of the stored variant. */
    public int maxDimension() {
        return maxDimension;
    }

    /** Lower-case name used in the {@code size} query param ({@code thumb}, {@code medium}). */
    public String paramValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Parses the {@code size} query param (case-insensitive). Jersey calls it to convert the param; an unknown
     * value throws {@link IllegalArgumentException}, which Jersey reports as an invalid parameter (400).
     */
    public static ImageSize fromString(final String value) {
        for (final ImageSize size : values()) {
            if (size.paramValue().equalsIgnoreCase(value == null ? "" : value.trim())) {
                return size;
            }
        }
        throw new IllegalArgumentException("Unknown image size: " + value);
    }
}
