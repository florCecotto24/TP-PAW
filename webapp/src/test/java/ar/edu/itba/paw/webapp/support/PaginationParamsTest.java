package ar.edu.itba.paw.webapp.support;

import javax.ws.rs.BadRequestException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PaginationParamsTest {

    @Test
    void testResolveRejectsPageSizeAboveMax() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class, () -> PaginationParams.resolve(1, 1000, 8, 100));
    }

    @Test
    void testResolveRejectsPageSizeZero() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class, () -> PaginationParams.resolve(1, 0, 8, 100));
    }

    @Test
    void testResolveRejectsNegativePageSize() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class, () -> PaginationParams.resolve(1, -5, 8, 100));
    }

    @Test
    void testResolveKeepsPageSizeAtMax() {
        // 1.Arrange / 2.Act
        final PaginationParams params = PaginationParams.resolve(1, 100, 8, 100);

        // 3.Assert
        assertEquals(100, params.getPageSize());
    }

    @Test
    void testResolveUsesDefaultWithoutPageSize() {
        // 1.Arrange / 2.Act
        final PaginationParams params = PaginationParams.resolve(1, null, 8, 100);

        // 3.Assert
        assertEquals(8, params.getPageSize());
    }

    @Test
    void testResolveClampsHugePageToAvoidIntOverflow() {
        // 1.Arrange / 2.Act — page*pageSize would overflow int without clamp
        final PaginationParams params = PaginationParams.resolve(30_000_000, 100, 8, 100);

        // 3.Assert
        assertEquals(Integer.MAX_VALUE / 100 + 1, params.getPage());
        assertEquals(100, params.getPageSize());
        final long offset = (long) params.getZeroBasedPage() * params.getPageSize();
        assertTrue(offset <= Integer.MAX_VALUE);
    }

    @Test
    void testResolveRejectsNegativePage() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class, () -> PaginationParams.resolve(-5, null, 8, 100));
    }

    @Test
    void testResolveRejectsPageZero() {
        // 1.Arrange / 2.Act / 3.Assert
        assertThrows(BadRequestException.class, () -> PaginationParams.resolve(0, null, 8, 100));
    }
}
