package ar.edu.itba.paw.webapp.support;

import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.services.location.LocationService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.dto.rest.NeighborhoodDto;

/**
 * HTTP binding for location catalog ({@code GET /neighborhoods}, {@code GET /neighborhoods/{id}}).
 */
@Component
public final class NeighborhoodCatalogSupport {

    private final LocationService locationService;

    @Autowired
    public NeighborhoodCatalogSupport(final LocationService locationService) {
        this.locationService = locationService;
    }

    public Response list(final PaginationParams paging, final UriInfo uriInfo) {
        final Page<Neighborhood> neighborhoodPage =
                locationService.findPage(paging.getZeroBasedPage(), paging.getPageSize());
        final List<NeighborhoodDto> dtos = neighborhoodPage.getContent().stream()
                .map(neighborhood -> NeighborhoodDto.from(neighborhood, uriInfo))
                .collect(Collectors.toList());
        return PaginationLinks.page(new GenericEntity<List<NeighborhoodDto>>(dtos) {},
                uriInfo, paging.getPage(), paging.getPageSize(), neighborhoodPage.getTotalItems());
    }

    public Response get(final long id, final UriInfo uriInfo) {
        final Neighborhood neighborhood = locationService.findNeighborhoodById(id)
                .orElseThrow(NotFoundException::new);
        return Response.ok(NeighborhoodDto.from(neighborhood, uriInfo)).build();
    }
}
