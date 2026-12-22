package ar.edu.itba.paw.models.util.search;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class MinimumRatingTest {

    @Test
    void testFromStarsReadsTheNumberOfStars() {
        // 1.Arrange
        final String stars = "4";

        // 2.Act
        final Optional<MinimumRating> rating = MinimumRating.fromStars(stars);

        // 3.Assert
        Assertions.assertEquals(Optional.of(MinimumRating.FOUR), rating);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"2", "6", "OVER_4", "four"})
    void testFromStarsHasNoRatingForAnythingElse(final String raw) {
        // 1.Arrange — a token that is not a minimum rating

        // 2.Act
        final Optional<MinimumRating> rating = MinimumRating.fromStars(raw);

        // 3.Assert
        Assertions.assertTrue(rating.isEmpty());
    }

    @Test
    void testACriteriaWithSeveralRatingsKeepsTheLeastDemanding() {
        // 1.Arrange
        final List<MinimumRating> asked = Arrays.asList(MinimumRating.FIVE, null, MinimumRating.FOUR);

        // 2.Act
        final OwnerCarSearchCriteria criteria =
                OwnerCarSearchCriteria.builderFor(1L).minimumRatings(asked).build();

        // 3.Assert
        Assertions.assertEquals(Optional.of(MinimumRating.FOUR), criteria.getMinimumRating());
    }
}
