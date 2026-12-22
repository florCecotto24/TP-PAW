package ar.edu.itba.paw.persistence.car;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.time.AppTimezone;

import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.bindParams;
import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.enumNames;
import static ar.edu.itba.paw.persistence.util.JpaQueryUtils.escapeLike;

@Transactional(readOnly = true)
@Repository
public class CarSearchJpaDao implements CarSearchDao {

    private static final ZoneId WALL_ZONE = AppTimezone.WALL_ZONE;

    private static final Map<String, String> CAR_BROWSE_SORT_COLUMNS = Map.of(
            "price",  "from_price.min_price",
            "date",   "c.created_at",
            "rating", "c.rating_avg"
    );

    @PersistenceContext
    private EntityManager em;

    private final CarCardAssembler cardAssembler;
    private final Clock clock;

    @Autowired
    public CarSearchJpaDao(final CarCardAssembler cardAssembler, final Clock clock) {
        this.cardAssembler = cardAssembler;
        this.clock = clock;
    }

    @Override
    public Page<CarCard> findSimilarCarCards(
            final long carId, final int page, final int pageSize, final LocalDate browseWallDate) {
        final Optional<Car> anchorOpt = em.createQuery(
                        "FROM Car c LEFT JOIN FETCH c.carModel m LEFT JOIN FETCH m.brand WHERE c.id = :id", Car.class)
                .setParameter("id", carId)
                .getResultList()
                .stream()
                .findFirst();
        if (anchorOpt.isEmpty()) {
            return new Page<>(List.of(), Math.max(0, page), Math.max(1, pageSize), 0L);
        }
        final Car.Type refType = anchorOpt.get().getType();
        final Map<String, Object> params = new HashMap<>();
        final StringBuilder fromWhere = new StringBuilder(browseFromWhere(params, browseWallDate, null, null))
                .append("AND c.id <> :carId ");
        params.put("carId", carId);
        if (refType != null) {
            fromWhere.append("AND UPPER(cm.type) = :refType ");
            params.put("refType", refType.name());
        }
        return loadCarCardsPage(
                fromWhere.toString(), params, "c.rating_avg DESC NULLS LAST, c.id ASC", page, pageSize);
    }

    @Override
    public Page<CarCard> getCheapestCarCards(
            final int page, final int pageSize,
            final LocalDate browseWallDate, final Long excludeOwnerUserId) {
        return loadCarCardsPage(
                "from_price.min_price ASC, c.id ASC", page, pageSize, browseWallDate, excludeOwnerUserId, null);
    }

    @Override
    public Page<CarCard> getMostRecentCarCards(
            final int page, final int pageSize,
            final LocalDate browseWallDate, final Long excludeOwnerUserId) {
        return loadCarCardsPage(
                "c.created_at DESC, c.id ASC", page, pageSize, browseWallDate, excludeOwnerUserId, null);
    }

    @Override
    public Page<CarCard> searchCarCards(final CarSearchCriteria criteria) {
        return loadCarCardsPage(
                buildCarBrowseOrderBy(criteria.getSortBy(), criteria.getSortDirection()),
                criteria.getPage(), criteria.getUiPageSize(),
                criteria.getBrowseWallDate(), criteria.getExcludeOwnerUserId(), criteria);
    }

    @Override
    public Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            final String brand, final String model, final Long excludeCarId) {
        // Aggregates the per-car minimum offered day price across the eligible active listings
        // for {@code brand}+{@code model} in a single round-trip. Previous version pulled every
        // per-car min into memory and folded them in Java, which scales linearly with how popular
        // the model is and adds nothing the database cannot do.
        //
        // We use a derived-table form so the outer aggregate operates on the per-car minima
        // rather than on the raw availability rows: a car with multiple OFFERED periods at
        // different prices must contribute exactly one price (its "from" price), otherwise high-price
        // periods would inflate AVG and break MAX.
        final Map<String, Object> params = new HashMap<>();
        params.put("brand", brand);
        params.put("model", model);
        params.put("today", today());
        // The persisted kind/status columns are lowercase (see enumDbValue / DB conventions). Other
        // queries in this DAO inline the CarQueries.KIND_OFFERED / CarQueries.STATUS_ACTIVE constants for that reason;
        // do the same here so the bound parameters match what's actually stored.
        final StringBuilder sql = new StringBuilder(
                "SELECT MIN(per_car.min_price), MAX(per_car.min_price), AVG(per_car.min_price), COUNT(*) "
                + "FROM (SELECT MIN(la.day_price) AS min_price "
                + "      FROM car_availability la "
                + "      JOIN cars c ON c.id = la.car_id "
                + "      JOIN users u ON u.id = c.owner_id "
                + "      JOIN car_models cm ON cm.id = c.model_id "
                + "      JOIN car_brands cb ON cb.id = cm.brand_id "
                + "      WHERE u.blocked = FALSE "
                + "      AND cm.validated = TRUE "
                + "      AND cb.validated = TRUE "
                + "      AND la.kind = '" + CarQueries.KIND_OFFERED + "' "
                + "      AND " + CarQueries.decidesSomeDay("la", "today") + " "
                + "      AND c.status = '" + CarQueries.STATUS_ACTIVE + "' "
                + "      AND LOWER(cb.name) = LOWER(:brand) "
                + "      AND LOWER(cm.name) = LOWER(:model) ");
        if (excludeCarId != null) {
            sql.append("      AND c.id <> :excludeCarId ");
            params.put("excludeCarId", excludeCarId);
        }
        sql.append("      GROUP BY c.id) per_car");

        final Object[] row = (Object[]) bindParams(em.createNativeQuery(sql.toString()), params).getSingleResult();
        if (row == null) {
            return Optional.empty();
        }
        // PostgreSQL returns null for MIN/MAX/AVG when the inner set is empty, and 0 for COUNT.
        final long count = ((Number) row[3]).longValue();
        if (count == 0L || row[0] == null || row[1] == null || row[2] == null) {
            return Optional.empty();
        }
        final BigDecimal min = CarQueries.toBigDecimal(row[0]);
        final BigDecimal max = CarQueries.toBigDecimal(row[1]);
        final BigDecimal avg = CarQueries.toBigDecimal(row[2]).setScale(4, RoundingMode.HALF_UP);
        return Optional.of(new CarPriceMarketInsight(min, max, avg, count));
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<CarModelPriceSample> findActiveDayPricesForBrandModelPairs(
            final List<String> brands, final List<String> models) {
        if (brands == null || brands.isEmpty()) {
            return List.of();
        }
        // Same eligibility rules and per-car MIN(day_price) shape as
        // findActiveDayPriceMarketInsightByBrandAndModel, but for every requested (brand, model) pair
        // in one round trip and without pre-aggregating: callers need the raw per-car samples so they
        // can exclude a specific car (their own) before computing min/max/avg themselves. This is what
        // resolveConsumerPriceMarketContexts uses to resolve a whole page of CarCards without issuing
        // one query per card.
        final Map<String, Object> params = new HashMap<>();
        params.put("today", today());
        final StringBuilder pairsClause = new StringBuilder();
        for (int i = 0; i < brands.size(); i++) {
            if (i > 0) {
                pairsClause.append(" OR ");
            }
            pairsClause.append("(LOWER(cb.name) = LOWER(:brand").append(i)
                    .append(") AND LOWER(cm.name) = LOWER(:model").append(i).append(")) ");
            params.put("brand" + i, brands.get(i));
            params.put("model" + i, models.get(i));
        }
        final String sql =
                // Explicit aliases on cb.name/cm.name: both columns are named "name" in their tables,
                // and Hibernate's native-query column auto-discovery rejects duplicate result aliases.
                "SELECT cb.name AS brand_name, cm.name AS model_name, per_car.car_id, per_car.min_price "
                        + "FROM (SELECT c.id AS car_id, c.model_id, MIN(la.day_price) AS min_price "
                        + "      FROM car_availability la "
                        + "      JOIN cars c ON c.id = la.car_id "
                        + CarQueries.OWNER_NOT_BLOCKED_JOIN
                        + "      WHERE la.kind = '" + CarQueries.KIND_OFFERED + "' "
                        + "      AND " + CarQueries.decidesSomeDay("la", "today") + " "
                        + "      AND c.status = '" + CarQueries.STATUS_ACTIVE + "' "
                        + "      GROUP BY c.id, c.model_id) per_car "
                        + "JOIN car_models cm ON cm.id = per_car.model_id AND cm.validated = TRUE "
                        + "JOIN car_brands cb ON cb.id = cm.brand_id AND cb.validated = TRUE "
                        + "WHERE " + pairsClause;

        final List<Object[]> rows = bindParams(em.createNativeQuery(sql), params).getResultList();
        final List<CarModelPriceSample> samples = new ArrayList<>(rows.size());
        for (final Object[] row : rows) {
            samples.add(new CarModelPriceSample(
                    (String) row[0], (String) row[1], ((Number) row[2]).longValue(), CarQueries.toBigDecimal(row[3])));
        }
        return samples;
    }

    /**
     * One page of the public browse: the COUNT and the page of ids share the same {@code FROM … WHERE}, so the total
     * always matches the content. {@code searchCriteria} is null for the browse shortcuts, which have no filters.
     */
    private Page<CarCard> loadCarCardsPage(
            final String orderBy,
            final int page,
            final int pageSize,
            final LocalDate browseWallDate,
            final Long excludeOwnerUserId,
            final CarSearchCriteria searchCriteria) {
        final Map<String, Object> params = new HashMap<>();
        final String fromWhere = browseFromWhere(params, browseWallDate, excludeOwnerUserId, searchCriteria);
        return loadCarCardsPage(fromWhere, params, orderBy, page, pageSize);
    }

    private Page<CarCard> loadCarCardsPage(
            final String fromWhere,
            final Map<String, Object> params,
            final String orderBy,
            final int page,
            final int pageSize) {
        final int safePage = Math.max(0, page);
        final int safePageSize = Math.max(1, pageSize);
        final long total = ((Number) bindParams(
                em.createNativeQuery("SELECT COUNT(*) " + fromWhere), params).getSingleResult()).longValue();
        params.put("limit", safePageSize);
        params.put("offset", safePage * safePageSize);
        final List<CarCard> content = loadCarCards(
                "SELECT c.id, from_price.min_price " + fromWhere
                        + "ORDER BY " + orderBy + " LIMIT :limit OFFSET :offset",
                params);
        return new Page<>(content, safePage, safePageSize, total);
    }

    /**
     * Active cars of the catalog with some day still offered, priced by {@link CarQueries#fromPrices}. The text and
     * neighborhood filters look at the meeting point, so they go on the availability row that makes the car eligible.
     */
    private String browseFromWhere(
            final Map<String, Object> params,
            final LocalDate browseWallDate,
            final Long excludeOwnerUserId,
            final CarSearchCriteria searchCriteria) {
        final StringBuilder sql = new StringBuilder(
                "FROM cars c "
                + CarQueries.OWNER_NOT_BLOCKED_JOIN
                + "INNER JOIN car_models cm ON cm.id = c.model_id AND cm.validated = TRUE "
                + "INNER JOIN car_brands cb ON cb.id = cm.brand_id AND cb.validated = TRUE "
                + "INNER JOIN " + CarQueries.fromPrices("today") + " from_price ON from_price.car_id = c.id "
                + "WHERE c.status = '" + CarQueries.STATUS_ACTIVE + "' "
                + "AND EXISTS (SELECT 1 FROM car_availability la WHERE la.car_id = c.id "
                + "AND la.kind = '" + CarQueries.KIND_OFFERED + "' "
                + "AND " + CarQueries.decidesSomeDay("la", "firstBookableDay") + " ");
        params.put("today", today());
        params.put("firstBookableDay", firstDayToOffer(browseWallDate, searchCriteria));
        if (searchCriteria != null) {
            appendMeetingPointFilters(sql, params, searchCriteria);
        }
        sql.append(") ");
        if (excludeOwnerUserId != null) {
            sql.append("AND c.owner_id <> :excludeOwnerUserId ");
            params.put("excludeOwnerUserId", excludeOwnerUserId);
        }
        if (searchCriteria != null) {
            appendCarSearchFilters(sql, params, searchCriteria);
        }
        return sql.toString();
    }

    private List<CarCard> loadCarCards(final String idsAndPricesSql, final Map<String, Object> params) {
        @SuppressWarnings("unchecked")
        final List<Object[]> rows = bindParams(em.createNativeQuery(idsAndPricesSql), params).getResultList();
        if (rows.isEmpty()) {
            return List.of();
        }
        final List<Long> orderedCarIds = new ArrayList<>();
        final Map<Long, BigDecimal> priceById = new HashMap<>();
        for (final Object[] row : rows) {
            final long id = ((Number) row[0]).longValue();
            orderedCarIds.add(id);
            priceById.put(id, CarQueries.toBigDecimal(row[1]));
        }
        return cardAssembler.assemble(orderedCarIds, priceById);
    }

    private static void appendMeetingPointFilters(
            final StringBuilder sql, final Map<String, Object> params, final CarSearchCriteria criteria) {
        if (criteria.getQuery() != null) {
            final String q = "%" + escapeLike(criteria.getQuery()) + "%";
            sql.append("AND (LOWER(cb.name) LIKE LOWER(:search) ESCAPE '\\' "
                    + "OR LOWER(cm.name) LIKE LOWER(:search) ESCAPE '\\' "
                    + "OR LOWER(COALESCE(c.description, '')) LIKE LOWER(:search) ESCAPE '\\' "
                    + "OR LOWER(CONCAT(COALESCE(la.start_point_street, ''), ' ', COALESCE(la.start_point_number, ''))) "
                    + "LIKE LOWER(:search) ESCAPE '\\') ");
            params.put("search", q);
        }
        if (!criteria.getNeighborhoodIds().isEmpty()) {
            sql.append("AND la.neighborhood_id IN (:searchNeighborhoodIds) ");
            params.put("searchNeighborhoodIds", criteria.getNeighborhoodIds());
        }
    }

    private void appendCarSearchFilters(
            final StringBuilder sql, final Map<String, Object> params,
            final CarSearchCriteria criteria) {
        if (!criteria.getTransmissions().isEmpty()) {
            sql.append("AND c.transmission IN (:transmissions) ");
            params.put("transmissions", enumNames(criteria.getTransmissions()));
        }
        if (!criteria.getPowertrains().isEmpty()) {
            sql.append("AND c.powertrain IN (:powertrains) ");
            params.put("powertrains", enumNames(criteria.getPowertrains()));
        }
        if (!criteria.getCarTypes().isEmpty()) {
            sql.append("AND cm.type IN (:carTypes) ");
            params.put("carTypes", enumNames(criteria.getCarTypes()));
        }
        if (criteria.getMinPrice() != null) {
            sql.append("AND from_price.min_price >= :minPrice ");
            params.put("minPrice", criteria.getMinPrice());
        }
        if (criteria.getMaxPrice() != null) {
            sql.append("AND from_price.min_price <= :maxPrice ");
            params.put("maxPrice", criteria.getMaxPrice());
        }
        appendPriceMarketPositionFilter(sql, params, criteria.getPriceMarketPositions());
        criteria.getMinimumRating().ifPresent(rating -> {
            sql.append("AND c.rating_avg >= :minRating ");
            params.put("minRating", rating.getStars());
        });
        if (criteria.isFlexibleSearch()) {
            appendFlexibleSearchFilter(sql, params, criteria);
        } else if (criteria.hasAvailabilityRange()) {
            final LocalDate searchFromWallDate = criteria.getAvailabilityRangeStart().atZone(WALL_ZONE).toLocalDate();
            final LocalDate searchUntilWallInclusive = lastDayOf(criteria);
            final long rangeDays = criteria.getRangeLengthDays();
            if (rangeDays > 0) {
                sql.append("AND c.minimum_rental_days <= :rangeLengthDays ");
                params.put("rangeLengthDays", (int) rangeDays);
            }
            sql.append("AND CAST(:searchFromWallDate AS DATE) >= :firstBookableDay AND ")
                    .append(CarQueries.canBookEveryDay(":searchFromWallDate", ":searchUntilWallInclusive"))
                    .append(" ");
            sql.append("AND NOT EXISTS (")
                    .append("SELECT 1 FROM reservations r WHERE r.car_id = c.id ")
                    .append("AND r.status IN (").append(CarQueries.ACTIVE_RESERVATION_STATUS_CSV).append(") ")
                    .append("AND r.start_date < :resWindowEnd AND r.end_date > :resWindowStart) ");
            params.put("searchFromWallDate", searchFromWallDate);
            params.put("searchUntilWallInclusive", searchUntilWallInclusive);
            params.put("resWindowEnd", Timestamp.from(criteria.getAvailabilityRangeEndExclusive()));
            params.put("resWindowStart", Timestamp.from(criteria.getAvailabilityRangeStart()));
        } else if (criteria.getAvailabilityRangeEndExclusive() != null) {
            appendOfferedUntilFilter(sql, params, criteria);
        }
    }

    /** With only an end date, one offered day up to it is enough. */
    private void appendOfferedUntilFilter(
            final StringBuilder sql, final Map<String, Object> params, final CarSearchCriteria criteria) {
        final LocalDate firstDay = firstBookableDay(criteria.getBrowseWallDate());
        final LocalDate lastDay = lastDayOf(criteria);
        if (firstDay.isAfter(lastDay)) {
            sql.append("AND 1 = 0 ");
            return;
        }
        sql.append("AND ").append(CarQueries.offersSomeDay(":firstBookableDay", ":searchLastDay")).append(" ");
        params.put("searchLastDay", lastDay);
    }

    private static LocalDate lastDayOf(final CarSearchCriteria criteria) {
        return criteria.getAvailabilityRangeEndExclusive().atZone(WALL_ZONE).toLocalDate().minusDays(1);
    }

    /** With only a start date, one offered day from it on is enough: the same check as the browse, from a later day. */
    private LocalDate firstDayToOffer(final LocalDate browseWallDate, final CarSearchCriteria criteria) {
        final LocalDate firstBookable = firstBookableDay(browseWallDate);
        if (criteria == null || criteria.isFlexibleSearch() || criteria.getAvailabilityRangeStart() == null
                || criteria.getAvailabilityRangeEndExclusive() != null) {
            return firstBookable;
        }
        final LocalDate from = criteria.getAvailabilityRangeStart().atZone(WALL_ZONE).toLocalDate();
        return from.isAfter(firstBookable) ? from : firstBookable;
    }

    /**
     * With {@code flexibleDays}, some stretch of that many days of the month has to be bookable; without it, one offered
     * day of the month is enough. Days before the first bookable one do not count.
     */
    private void appendFlexibleSearchFilter(
            final StringBuilder sql, final Map<String, Object> params,
            final CarSearchCriteria criteria) {
        final YearMonth month = criteria.getFlexibleMonth();
        final LocalDate firstBookable = firstBookableDay(criteria.getBrowseWallDate());
        final LocalDate firstDay = month.atDay(1).isBefore(firstBookable) ? firstBookable : month.atDay(1);
        final LocalDate lastDay = month.atEndOfMonth();
        final Integer flexDays = criteria.getFlexibleDays();
        final LocalDate lastStart = flexDays == null ? lastDay : lastDay.minusDays(flexDays - 1L);
        if (firstDay.isAfter(lastStart)) {
            sql.append("AND 1 = 0 ");
            return;
        }
        params.put("flexFirstDay", firstDay);
        if (flexDays == null) {
            sql.append("AND ").append(CarQueries.offersSomeDay(":flexFirstDay", ":flexLastDay")).append(" ");
            params.put("flexLastDay", lastDay);
            return;
        }
        sql.append("AND c.minimum_rental_days <= :flexibleDays ")
                .append("AND EXISTS (")
                .append("SELECT 1 FROM generate_series(")
                .append("CAST(:flexFirstDay AS TIMESTAMP), CAST(:flexLastStart AS TIMESTAMP), INTERVAL '1 day'")
                .append(") AS w(window_start) ")
                .append("WHERE ")
                .append(CarQueries.canBookEveryDay(
                        "CAST(w.window_start AS DATE)", "(CAST(w.window_start AS DATE) + (:flexibleDays - 1))"))
                .append(" AND NOT EXISTS (")
                .append("SELECT 1 FROM reservations r ")
                .append("WHERE r.car_id = c.id ")
                .append("AND r.status IN (").append(CarQueries.ACTIVE_RESERVATION_STATUS_CSV).append(") ")
                .append("AND r.start_date < ((w.window_start + (:flexibleDays * INTERVAL '1 day')) AT TIME ZONE :wallZone) ")
                .append("AND r.end_date > (w.window_start AT TIME ZONE :wallZone)")
                .append(")) ");
        params.put("flexLastStart", lastStart);
        params.put("flexibleDays", flexDays);
        params.put("wallZone", AppTimezone.ID);
    }

    /**
     * Keeps cars whose "from" price falls in {@code position} vs the peer
     * brand/model average (same thresholds as {@link CarPriceMarketInsight#classifyDayPrice}),
     * with at least {@link CarPriceMarketInsight#MIN_COMPARABLE_CARS} other active comparable cars.
     */
    private static void appendPriceMarketPositionFilter(
            final StringBuilder sql,
            final Map<String, Object> params,
            final Collection<PriceMarketPosition> positions) {
        if (positions == null || positions.isEmpty()) {
            return;
        }
        final Set<PriceMarketPosition> distinct = EnumSet.copyOf(positions);
        if (distinct.size() == PriceMarketPosition.values().length) {
            // Every market band selected -> equivalent to no filter.
            return;
        }
        sql.append("AND EXISTS (")
                .append("SELECT 1 FROM (")
                .append("  SELECT AVG(peer.min_price) AS avg_price, COUNT(*) AS sample_count ")
                .append("  FROM (")
                .append("    SELECT MIN(la_peer.day_price) AS min_price ")
                .append("    FROM car_availability la_peer ")
                .append("    JOIN cars c_peer ON c_peer.id = la_peer.car_id ")
                .append("    JOIN users u_peer ON u_peer.id = c_peer.owner_id ")
                .append("    JOIN car_models cm_peer ON cm_peer.id = c_peer.model_id AND cm_peer.validated = TRUE ")
                .append("    JOIN car_brands cb_peer ON cb_peer.id = cm_peer.brand_id AND cb_peer.validated = TRUE ")
                .append("    WHERE u_peer.blocked = FALSE ")
                .append("    AND la_peer.kind = '").append(CarQueries.KIND_OFFERED).append("' ")
                .append("    AND ").append(CarQueries.decidesSomeDay("la_peer", "today")).append(" ")
                .append("    AND c_peer.status = '").append(CarQueries.STATUS_ACTIVE).append("' ")
                .append("    AND c_peer.id <> c.id ")
                .append("    AND c_peer.model_id = c.model_id ")
                .append("    GROUP BY c_peer.id")
                .append("  ) peer")
                .append(") market ")
                .append("WHERE market.sample_count >= :minComparableCars ");
        params.put("minComparableCars", CarPriceMarketInsight.MIN_COMPARABLE_CARS);
        final List<String> conditions = new ArrayList<>();
        boolean needsBelowThreshold = false;
        boolean needsAboveThreshold = false;
        for (final PriceMarketPosition position : distinct) {
            switch (position) {
                case BELOW_MARKET -> {
                    conditions.add("from_price.min_price <= market.avg_price * :belowMarketThreshold");
                    needsBelowThreshold = true;
                }
                case AT_MARKET -> {
                    conditions.add("(from_price.min_price > market.avg_price * :belowMarketThreshold "
                            + "AND from_price.min_price <= market.avg_price * :aboveMarketThreshold)");
                    needsBelowThreshold = true;
                    needsAboveThreshold = true;
                }
                case ABOVE_MARKET -> {
                    conditions.add("from_price.min_price > market.avg_price * :aboveMarketThreshold");
                    needsAboveThreshold = true;
                }
            }
        }
        sql.append("AND (").append(String.join(" OR ", conditions)).append(")) ");
        if (needsBelowThreshold) {
            params.put("belowMarketThreshold", CarPriceMarketInsight.BELOW_MARKET_THRESHOLD);
        }
        if (needsAboveThreshold) {
            params.put("aboveMarketThreshold", CarPriceMarketInsight.ABOVE_MARKET_THRESHOLD);
        }
    }

    /** The callers pass the pickup-lead floor; without it, any day from today on counts. */
    private LocalDate firstBookableDay(final LocalDate browseWallDate) {
        return browseWallDate != null ? browseWallDate : today();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(WALL_ZONE));
    }

    private static String buildCarBrowseOrderBy(final String sortBy, final String sortDirection) {
        final String dir = "asc".equalsIgnoreCase(sortDirection) ? "ASC" : "DESC";
        if ("name".equals(sortBy)) {
            return "LOWER(cb.name) " + dir + ", LOWER(cm.name) " + dir + ", c.id ASC";
        }
        final String col = CAR_BROWSE_SORT_COLUMNS.getOrDefault(sortBy, "c.created_at");
        if ("rating".equals(sortBy)) {
            return col + " " + dir + " NULLS LAST, c.created_at DESC, c.id ASC";
        }
        return col + " " + dir + ", c.id ASC";
    }
}
