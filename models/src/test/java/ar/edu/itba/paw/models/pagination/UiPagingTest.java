package ar.edu.itba.paw.models.pagination;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class UiPagingTest {

    @ParameterizedTest
    @CsvSource({"0, 1", "8, 1", "9, 2"})
    void testTotalPagesRoundsUpAndIsNeverZero(final int totalItems, final int expected) {
        // 1.Arrange / 2.Act
        final int pages = UiPaging.totalPages(totalItems, 8);

        // 3.Assert
        Assertions.assertEquals(expected, pages);
    }
}
