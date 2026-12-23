package ar.edu.itba.paw.webapp.support;

import javax.ws.rs.BadRequestException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.util.search.SortOrder;

class RestCarSortMapperTest {

    @Test
    void testADocumentedTokenIsReadInAnyCaseAndWithSpaces() {
        // 2.Act
        final SortOrder order = RestCarSortMapper.toSortOrder(" Price_Desc ");

        // 3.Assert
        Assertions.assertEquals(SortOrder.PRICE_DESC, order);
    }

    @Test
    void testWithoutASortTheNewestCarsComeFirst() {
        // 2.Act
        final SortOrder order = RestCarSortMapper.toSortOrder(null);

        // 3.Assert
        Assertions.assertEquals(SortOrder.NEWEST, order);
    }

    @Test
    void testATokenTheCarListsDoNotOfferIsABadRequest() {
        // 2.Act / 3.Assert
        final BadRequestException error = Assertions.assertThrows(
                BadRequestException.class, () -> RestCarSortMapper.toSortOrder("oldest"));
        Assertions.assertEquals(MessageKeys.ERROR_UNKNOWN_SORT, error.getMessage());
    }
}
