package ar.edu.itba.paw.webapp.api.common;

import java.net.URI;
import java.util.Set;

import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class PaginationLinksTest {

    private static final String REQUEST = "http://localhost/paw-2026a-08/api/cars?sort=recent&page=2&pageSize=10";

    @Test
    void testNextLinkIsAbsoluteAndKeepsTheFilters() {
        // 1.Arrange
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getRequestUri()).thenReturn(URI.create(REQUEST));
        final Response.ResponseBuilder builder = Response.ok();

        // 2.Act
        PaginationLinks.add(builder, uriInfo, 2, 10, 35);

        // 3.Assert
        final URI next = builder.build().getLink("next").getUri();
        Assertions.assertEquals("http://localhost/paw-2026a-08/api/cars", next.getScheme() + "://"
                + next.getAuthority() + next.getPath());
        Assertions.assertEquals(Set.of("sort=recent", "page=3", "pageSize=10"),
                Set.of(next.getQuery().split("&")));
    }

    @Test
    void testLastPageHasNoNextLink() {
        // 1.Arrange
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getRequestUri()).thenReturn(URI.create(REQUEST));
        final Response.ResponseBuilder builder = Response.ok();

        // 2.Act
        PaginationLinks.add(builder, uriInfo, 4, 10, 35);

        // 3.Assert
        Assertions.assertNull(builder.build().getLink("next"));
    }
}
