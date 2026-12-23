package ar.edu.itba.paw.webapp.support;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.models.util.search.SortOrder;

class RestReservationSortMapperTest {

    @Test
    void testTheOldestSortListsTheFirstCreatedFirst() {
        // 2.Act
        final SortOrder order = RestReservationSortMapper.toSortOrder("oldest");

        // 3.Assert
        Assertions.assertEquals(SortOrder.OLDEST, order);
    }

    @Test
    void testASortOfTheCarListIsUnknownForReservations() {
        // 2.Act
        final boolean known = RestReservationSortMapper.isKnown("rating_desc");

        // 3.Assert
        Assertions.assertFalse(known);
    }
}
