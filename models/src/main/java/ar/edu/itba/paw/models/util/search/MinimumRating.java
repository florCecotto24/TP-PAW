package ar.edu.itba.paw.models.util.search;

import java.util.Arrays;
import java.util.Optional;

/** Lowest average rating a car needs to match a search, in stars. Declared from the least to the most demanding. */
public enum MinimumRating {
    THREE(3),
    FOUR(4),
    FIVE(5);

    private final int stars;

    MinimumRating(final int stars) {
        this.stars = stars;
    }

    public int getStars() {
        return stars;
    }

    public static Optional<MinimumRating> fromStars(final String raw) {
        return Arrays.stream(values())
                .filter(rating -> raw != null && String.valueOf(rating.stars).equals(raw.trim()))
                .findFirst();
    }
}
