package ar.edu.itba.paw.models.pagination;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UiPagingTest {

    @ParameterizedTest
    @CsvSource({"0, 1", "8, 1", "9, 2"})
    void testTotalPagesRoundsUpAndIsNeverZero(final int totalItems, final int expected) {
        // 2.Act
        final int pages = UiPaging.totalPages(totalItems, 8);

        // 3.Assert
        Assertions.assertEquals(expected, pages);
    }

    @ParameterizedTest
    @CsvSource({"99, 9, 1", "-3, 5, 0"})
    void testClampZeroBasedPageStaysWithinTheCollection(final int page, final int totalItems, final int expected) {
        // 2.Act
        final int clamped = UiPaging.clampZeroBasedPage(page, totalItems, 8);

        // 3.Assert
        Assertions.assertEquals(expected, clamped);
    }
}
