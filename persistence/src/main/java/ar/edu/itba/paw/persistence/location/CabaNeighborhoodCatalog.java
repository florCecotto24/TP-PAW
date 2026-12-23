package ar.edu.itba.paw.persistence.location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import javax.annotation.PostConstruct;
import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.persistence.Query;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.location.LocationDao;
import ar.edu.itba.paw.persistence.support.NativeRows;

/**
 * Neighborhood catalog in memory: a single query on bean init (Spring context startup).
 * The data comes from the {@code neighborhoods} table, which only a migration changes. The pages of the
 * public catalog are read from the database.
 */
@Component
@Primary
public final class CabaNeighborhoodCatalog implements LocationDao {

    @PersistenceContext
    private EntityManager em;

    private List<Neighborhood> allSortedByName;
    private Map<Long, Neighborhood> byId;

    @PostConstruct
    private void load() {
        final List<Neighborhood> rows = em.createQuery(
                "FROM Neighborhood n ORDER BY n.id", Neighborhood.class)
                .getResultList();
        if (rows.isEmpty()) {
            throw new IllegalStateException(
                    "Neighborhoods table is empty; verify Flyway migrations and the seed of the database.");
        }
        final Map<Long, Neighborhood> map = new HashMap<>();
        for (final Neighborhood n : rows) {
            map.put(n.getId(), n);
        }
        this.byId = Collections.unmodifiableMap(map);
        final List<Neighborhood> sorted = new ArrayList<>(map.values());
        sorted.sort(Comparator.comparing(Neighborhood::getName, String.CASE_INSENSITIVE_ORDER));
        this.allSortedByName = Collections.unmodifiableList(sorted);
    }

    @Override
    public List<Neighborhood> findAllNeighborhoods() {
        return allSortedByName;
    }

    @Override
    public Page<Neighborhood> findPage(final int page, final int pageSize) {
        final int safePage = Math.max(0, page);
        final int safePageSize = Math.max(1, pageSize);

        final long total = ((Number) em.createNativeQuery("SELECT COUNT(*) FROM neighborhoods")
                .getSingleResult()).longValue();

        final Query idQuery = em.createNativeQuery(
                "SELECT n.id FROM neighborhoods n ORDER BY LOWER(n.name) ASC, n.id ASC LIMIT :limit OFFSET :offset");
        idQuery.setParameter("limit", safePageSize);
        idQuery.setParameter("offset", safePage * safePageSize);
        final List<Long> ids = NativeRows.numbers(idQuery).stream().map(Number::longValue).collect(Collectors.toList());
        if (ids.isEmpty()) {
            return new Page<>(List.of(), safePage, safePageSize, total);
        }

        final List<Neighborhood> content = em.createQuery(
                        "FROM Neighborhood n WHERE n.id IN :ids ORDER BY LOWER(n.name), n.id", Neighborhood.class)
                .setParameter("ids", ids)
                .getResultList();
        return new Page<>(content, safePage, safePageSize, total);
    }

    @Override
    public Optional<Neighborhood> findNeighborhoodById(final long neighborhoodId) {
        return Optional.ofNullable(byId.get(neighborhoodId));
    }
}
