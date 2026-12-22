package ar.edu.itba.paw.persistence.location;

import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.dto.Page;

/** Read-only neighborhood catalog. */
public interface LocationDao {

    List<Neighborhood> findAllNeighborhoods();

    /** One page of the catalog by name; {@code page} counts from 0. */
    Page<Neighborhood> findPage(int page, int pageSize);

    Optional<Neighborhood> findNeighborhoodById(long neighborhoodId);
}
