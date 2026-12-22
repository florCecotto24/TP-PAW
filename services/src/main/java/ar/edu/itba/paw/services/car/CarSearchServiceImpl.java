package ar.edu.itba.paw.services.car;


import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.time.format.DateTimeParseException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.location.Neighborhood;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.models.util.time.WallDateTimeParsing;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.util.NeighborhoodNameMatcher;

import ar.edu.itba.paw.services.location.LocationService;
/**
 * Search-criteria construction service. Architectural rule: this impl no longer touches
 * {@code CarDao} — the actual query/browse methods (cheapest, most-recent, search, owner cards,
 * similar) live on {@link CarServiceImpl} which owns the DAO.
 *
 * <p>Pagination rule: this impl does not read any pagination policy. Controllers inject
 * {@code AppPaginationProperties} (webapp) and pass {@code uiPageSize}/{@code pageSize} into the
 * builder methods. The persistence layer reads its own DB fetch window.</p>
 */
@Service
public class CarSearchServiceImpl implements CarSearchService {

    private final ReservationTimingPolicy reservationTimingPolicy;
    private final LocationService locationService;

    @Autowired
    public CarSearchServiceImpl(
            final ReservationTimingPolicy reservationTimingPolicy,
            final LocationService locationService) {
        this.reservationTimingPolicy = reservationTimingPolicy;
        this.locationService = locationService;
    }

    @Override
    @Transactional(readOnly = true)
    public CarSearchCriteria buildSearchCriteria(final CarSearchRequest request) {
        final String query = request.getQuery();
        final String from = request.getFrom();
        final String until = request.getUntil();
        final boolean flexible = request.isFlexible();
        final String flexMonth = request.getFlexMonth();
        final Integer flexDays = request.getFlexDays();
        final BigDecimal priceMin = request.getPriceMin();
        final BigDecimal priceMax = request.getPriceMax();
        final String sort = request.getSort();

        final BigDecimal minPrice = priceMin != null && priceMin.compareTo(BigDecimal.ZERO) >= 0 ? priceMin : null;
        final BigDecimal maxPrice = priceMax != null && priceMax.compareTo(BigDecimal.ZERO) >= 0 ? priceMax : null;
        final String[] sortParts = (sort != null && !sort.isBlank()) ? sort.split(",", 2) : new String[0];
        final String sortBy = sortParts.length > 0 ? sortParts[0].trim() : "date";
        final String sortDir = sortParts.length > 1 ? sortParts[1].trim() : "desc";
        final LocalDate browseWallDate = publicBrowseMinBookableWallDate();
        final List<Long> mergedNeighborhoodIds = mergeNeighborhoodIdsForSearch(query, request.getNeighborhoodIds());
        final CarSearchCriteria.Builder builder = CarSearchCriteria.builder()
                .query(query)
                .transmissions(request.getTransmissions())
                .powertrains(request.getPowertrains())
                .carTypes(request.getCategories())
                .minPrice(minPrice)
                .maxPrice(maxPrice)
                .minimumRatings(request.getMinimumRatings())
                .page(request.getPage())
                .uiPageSize(request.getUiPageSize())
                .sortBy(sortBy)
                .sortDirection(sortDir)
                .browseWallDate(browseWallDate)
                .excludeOwnerUserId(null)
                .neighborhoodIds(mergedNeighborhoodIds)
                .priceMarketPositions(PriceMarketPosition.asFilter(request.getPriceMarketPositions()));
        if (flexible && flexMonth != null && !flexMonth.isBlank()) {
            java.time.YearMonth parsedMonth = null;
            try {
                parsedMonth = YearMonth.parse(flexMonth);
            } catch (final DateTimeParseException ignored) {
                // invalid month string — fall back to no filter
            }
            if (parsedMonth != null) {
                final Integer clampedDays = flexDays != null && flexDays >= 1
                        && flexDays <= parsedMonth.lengthOfMonth() ? flexDays : null;
                builder.flexibleMonth(parsedMonth).flexibleDays(clampedDays);
            }
        } else {
            Instant rangeStart = WallDateTimeParsing.parseSearchFilterRangeStartInstant(from);
            Instant rangeEndExclusive = WallDateTimeParsing.parseSearchFilterRangeEndExclusiveInstant(until);
            if (rangeStart != null && rangeEndExclusive != null && !rangeEndExclusive.isAfter(rangeStart)) {
                final Instant rs = WallDateTimeParsing.parseSearchFilterRangeStartInstant(until);
                final Instant re = WallDateTimeParsing.parseSearchFilterRangeEndExclusiveInstant(from);
                rangeStart = rs;
                rangeEndExclusive = re;
            }
            if (rangeStart == null || rangeEndExclusive == null || !rangeEndExclusive.isAfter(rangeStart)) {
                rangeStart = null;
                rangeEndExclusive = null;
            }
            builder.availabilityRange(rangeStart, rangeEndExclusive);
        }
        return builder.build();
    }

    /**
     * Deliberately NOT {@code @Transactional}: criteria builder only (enum/string normalization),
     * no DAO / EntityManager on this path.
     */
    @Override
    public OwnerCarSearchCriteria buildOwnerCarSearchCriteria(
            final long ownerId,
            final List<Car.Type> category,
            final List<Car.Transmission> transmission,
            final List<Car.Powertrain> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<Car.Status> carStatus,
            final List<MinimumRating> rating,
            final String textQuery,
            final int page,
            final int pageSize,
            final String sort) {
        // /my-cars hub: surfacing cars with pending refund-proof obligations at the top is the desired UX.
        // The counterparty profile grid uses the overload that takes excludeCarId and keeps the flag false.
        return buildOwnerCarSearchCriteriaInternal(
                ownerId, category, transmission, powertrain, priceMin, priceMax,
                carStatus, rating, textQuery, page, pageSize, sort, null, /* prioritizeRefundPending */ true);
    }

    /**
     * Deliberately NOT {@code @Transactional}: criteria builder only (no persistence).
     */
    @Override
    public OwnerCarSearchCriteria buildOwnerCarSearchCriteria(
            final long ownerId,
            final List<Car.Type> category,
            final List<Car.Transmission> transmission,
            final List<Car.Powertrain> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<Car.Status> carStatus,
            final List<MinimumRating> rating,
            final String textQuery,
            final int page,
            final int pageSize,
            final String sort,
            final Long excludeCarId) {
        return buildOwnerCarSearchCriteriaInternal(
                ownerId, category, transmission, powertrain, priceMin, priceMax,
                carStatus, rating, textQuery, page, pageSize, sort, excludeCarId,
                /* prioritizeRefundPending */ false);
    }

    /**
     * Deliberately NOT {@code @Transactional}: pure clock arithmetic (now + lead hours) on WALL_ZONE;
     * reads only {@link ReservationTimingPolicy} — no DAO / EntityManager.
     */
    @Override
    public LocalDate publicBrowseMinBookableWallDate() {
        return LocalDate.ofInstant(
                Instant.now().plus(reservationTimingPolicy.getPickupLeadHours(), ChronoUnit.HOURS),
                AppTimezone.WALL_ZONE);
    }

    private OwnerCarSearchCriteria buildOwnerCarSearchCriteriaInternal(
            final long ownerId,
            final List<Car.Type> category,
            final List<Car.Transmission> transmission,
            final List<Car.Powertrain> powertrain,
            final BigDecimal priceMin,
            final BigDecimal priceMax,
            final List<Car.Status> carStatus,
            final List<MinimumRating> rating,
            final String textQuery,
            final int page,
            final int pageSize,
            final String sort,
            final Long excludeCarId,
            final boolean prioritizeRefundPending) {
        final BigDecimal minPrice = priceMin != null && priceMin.compareTo(BigDecimal.ZERO) >= 0 ? priceMin : null;
        final BigDecimal maxPrice = priceMax != null && priceMax.compareTo(BigDecimal.ZERO) >= 0 ? priceMax : null;
        // OwnerCarSearchCriteria persists statuses as the lowercase DB token (matches Car.Status
        // converter); the previous LISTING_STATUSES whitelist hard-coded {active,paused,finished}
        // which mismatched the dropdown options the SPA exposes. Trusting the typed enum
        // list lets every Car.Status value flow through correctly.
        final List<String> statuses = enumDbTokens(carStatus);
        final String[] sortParts = (sort != null && !sort.isBlank()) ? sort.split(",", 2) : new String[0];
        final String sortBy = sortParts.length > 0 ? sortParts[0].trim() : "date";
        final String sortDir = sortParts.length > 1 ? sortParts[1].trim() : "desc";
        return OwnerCarSearchCriteria.builderFor(ownerId)
                .page(page)
                .pageSize(pageSize)
                .carStatusFilters(statuses)
                .textQuery(textQuery)
                .carTypes(category)
                .transmissions(transmission)
                .powertrains(powertrain)
                .minPrice(minPrice)
                .maxPrice(maxPrice)
                .minimumRatings(rating)
                .sortBy(sortBy)
                .sortDirection(sortDir)
                .excludeCarId(excludeCarId)
                .prioritizeRefundPending(prioritizeRefundPending)
                .build();
    }

    private List<Long> mergeNeighborhoodIdsForSearch(
            final String query, final List<Long> explicitNeighborhoodIds) {
        final String q = query != null ? query.trim() : "";
        final boolean hasExplicit = explicitNeighborhoodIds != null && !explicitNeighborhoodIds.isEmpty();
        if (!hasExplicit && q.isEmpty()) {
            return List.of();
        }
        // Single fetch for both branches: validating each explicit id used to issue one
        // findNeighborhoodById(...) per id (N+1) even though the fuzzy-match branch already
        // pulls the full neighborhood catalog. Loading once and filtering in memory keeps the
        // call count at 1 regardless of how many ids the request carries.
        final List<Neighborhood> allNeighborhoods = locationService.findAllNeighborhoods();
        final Set<Long> validIds = new HashSet<>(allNeighborhoods.size());
        for (final Neighborhood n : allNeighborhoods) {
            validIds.add(n.getId());
        }
        final LinkedHashSet<Long> merged = new LinkedHashSet<>();
        if (hasExplicit) {
            for (final Long id : explicitNeighborhoodIds) {
                if (id != null && id > 0L && validIds.contains(id)) {
                    merged.add(id);
                }
            }
        }
        if (!q.isEmpty()) {
            merged.addAll(NeighborhoodNameMatcher.idsMatchingFuzzyTokens(
                    q,
                    allNeighborhoods,
                    2,
                    3));
        }
        return List.copyOf(merged);
    }

    /**
     * Lowercase DB tokens for any non-null entry (matches {@code Car.StatusConverter} /
     * {@code Reservation.StatusConverter} which persist {@code name().toLowerCase()}). Used by
     * {@code OwnerCarSearchCriteria.carStatusFilters} which feeds a native SQL {@code IN} clause
     * over {@code cars.status}.
     */
    private static <E extends Enum<E>> List<String> enumDbTokens(final List<E> raw) {
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyList();
        }
        final LinkedHashSet<String> out = new LinkedHashSet<>();
        for (final E e : raw) {
            if (e != null) {
                out.add(e.name().toLowerCase(Locale.ROOT));
            }
        }
        return new ArrayList<>(out);
    }
}
