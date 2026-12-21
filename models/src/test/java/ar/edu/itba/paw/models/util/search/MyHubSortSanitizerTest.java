package ar.edu.itba.paw.models.util.search;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class MyHubSortSanitizerTest {

    private static final String DEFAULT_SORT = "date,desc";

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"   ", "drop,table", "DATE,DESC"})
    void testSanitizeFallsBackToTheDefaultForAMissingOrUnknownSort(final String requested) {
        // 1.Arrange / 2.Act
        final String result = MyHubSortSanitizer.sanitize(requested, DEFAULT_SORT);

        // 3.Assert
        Assertions.assertEquals(DEFAULT_SORT, result);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "date,asc", "date,desc", "price,asc", "price,desc", "rating,asc", "rating,desc", "name,asc", "name,desc"})
    void testSanitizeKeepsAWhitelistedSort(final String requested) {
        // 1.Arrange / 2.Act
        final String result = MyHubSortSanitizer.sanitize(requested, DEFAULT_SORT);

        // 3.Assert
        Assertions.assertEquals(requested, result);
    }
}
