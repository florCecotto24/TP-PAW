package ar.edu.itba.paw.webapp.api.common;

import java.net.URI;
import java.util.List;
import java.util.Set;

import javax.ws.rs.core.GenericEntity;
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

    @Test
    void testPastTheEndThePreviousLinkIsTheLastPage() {
        // 1.Arrange — 35 items are 4 pages of 10
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getRequestUri()).thenReturn(URI.create(REQUEST));
        final Response.ResponseBuilder builder = Response.ok();

        // 2.Act
        PaginationLinks.add(builder, uriInfo, 9, 10, 35);

        // 3.Assert
        Assertions.assertTrue(builder.build().getLink("prev").getUri().getQuery().contains("page=4"));
    }

    @Test
    void testAPageWithItemsCarriesTheTotalAndTheLinks() {
        // 1.Arrange
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getRequestUri()).thenReturn(URI.create(REQUEST));

        // 2.Act
        final Response response =
                PaginationLinks.page(new GenericEntity<List<String>>(List.of("car")) {}, uriInfo, 2, 10, 35);

        // 3.Assert
        Assertions.assertEquals(200, response.getStatus());
        Assertions.assertEquals("35", response.getHeaderString(PaginationLinks.TOTAL_COUNT_HEADER));
        Assertions.assertNotNull(response.getLink("next"));
    }

    @Test
    void testAPageWithoutItemsIsANoContentWithoutTheTotal() {
        // 1.Arrange
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getRequestUri()).thenReturn(URI.create(REQUEST));

        // 2.Act
        final Response response =
                PaginationLinks.page(new GenericEntity<List<String>>(List.of()) {}, uriInfo, 9, 10, 35);

        // 3.Assert
        Assertions.assertEquals(204, response.getStatus());
        Assertions.assertNull(response.getHeaderString(PaginationLinks.TOTAL_COUNT_HEADER));
    }

    @Test
    void testAnEmptyPagePastTheEndIsANoContent() {
        // 1.Arrange
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getRequestUri()).thenReturn(URI.create(REQUEST));

        // 2.Act
        final Response response = PaginationLinks.emptyPage(uriInfo, 9, 10, 35);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testAnEmptyPagePastTheEndLinksToTheLastPage() {
        // 1.Arrange
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);
        Mockito.when(uriInfo.getRequestUri()).thenReturn(URI.create(REQUEST));

        // 2.Act
        final Response response = PaginationLinks.emptyPage(uriInfo, 9, 10, 35);

        // 3.Assert
        Assertions.assertTrue(response.getLink("last").getUri().getQuery().contains("page=4"));
    }

    @Test
    void testAnEmptyCollectionHasNoPageLinks() {
        // 1.Arrange
        final UriInfo uriInfo = Mockito.mock(UriInfo.class);

        // 2.Act
        final Response response = PaginationLinks.emptyPage(uriInfo, 1, 10, 0);

        // 3.Assert
        Assertions.assertTrue(response.getLinks().isEmpty());
    }
}
