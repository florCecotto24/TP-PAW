package ar.edu.itba.paw.services.car;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarModelPriceSample;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.PriceMarketPosition;
import ar.edu.itba.paw.models.util.search.CarSearchCriteria;
import ar.edu.itba.paw.models.util.search.CarSearchRequest;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.OwnerCarSearchCriteria;
import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.persistence.car.CarSearchDao;
import ar.edu.itba.paw.policy.ReservationTimingPolicy;
import ar.edu.itba.paw.services.location.LocationService;
import ar.edu.itba.paw.util.NeighborhoodNameMatcher;

/** The page sizes come with each request: the controllers read them from {@code AppPaginationProperties}. */
@Service
public class CarSearchServiceImpl implements CarSearchService {

    private static final int NEIGHBORHOOD_MAX_TYPOS = 2;
    private static final int NEIGHBORHOOD_MIN_TOKEN_LENGTH = 3;

    private final CarSearchDao carSearchDao;
    private final CarMarketInsightService carMarketInsightService;
    private final ReservationTimingPolicy reservationTimingPolicy;
    private final LocationService locationService;
    private final Clock clock;

    @Autowired
    public CarSearchServiceImpl(
            final CarSearchDao carSearchDao,
            final CarMarketInsightService carMarketInsightService,
            final ReservationTimingPolicy reservationTimingPolicy,
            final LocationService locationService,
            final Clock clock) {
        this.carSearchDao = carSearchDao;
        this.carMarketInsightService = carMarketInsightService;
        this.reservationTimingPolicy = reservationTimingPolicy;
        this.locationService = locationService;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> findSimilarCarCards(final long carId, final int page, final int pageSize) {
        return carMarketInsightService.withMarketContext(carSearchDao.findSimilarCarCards(
                carId, page, pageSize, publicBrowseMinBookableWallDate()));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> browseCarCards(final CarSearchRequest request) {
        return carMarketInsightService.withMarketContext(findBrowsedCards(request));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CarPriceMarketInsight> findActiveDayPriceMarketInsightByBrandAndModel(
            final String brand, final String model, final Long excludeCarId) {
        return carSearchDao.findActiveDayPriceMarketInsightByBrandAndModel(brand, model, excludeCarId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CarModelPriceSample> findActiveDayPricesForBrandModelPairs(
            final List<String> brands, final List<String> models) {
        return carSearchDao.findActiveDayPricesForBrandModelPairs(brands, models);
    }

    private Page<CarCard> getCheapestCarCards(final int page, final int pageSize) {
        // Home browse intentionally does not exclude the viewer's own cars: owners want to see
        // how their own listings render alongside the rest of the catalog.
        // Bookable eligibility is the DAO SQL predicate (some day still offered from browseWallDate on):
        // one COUNT + one ID page, memory O(pageSize) — no JVM catalogue materialisation.
        return carSearchDao.getCheapestCarCards(page, pageSize, publicBrowseMinBookableWallDate(), null);
    }

    private Page<CarCard> getMostRecentCarCards(final int page, final int pageSize) {
        return carSearchDao.getMostRecentCarCards(page, pageSize, publicBrowseMinBookableWallDate(), null);
    }

    private Page<CarCard> findBrowsedCards(final CarSearchRequest request) {
        if (request.hasNoFilters()) {
            if ("price,asc".equals(request.getSort())) {
                return getCheapestCarCards(request.getPage(), request.getUiPageSize());
            }
            if ("date,desc".equals(request.getSort())) {
                return getMostRecentCarCards(request.getPage(), request.getUiPageSize());
            }
        }
        return carSearchDao.searchCarCards(buildSearchCriteria(request));
    }

    CarSearchCriteria buildSearchCriteria(final CarSearchRequest request) {
        final String query = request.getQuery();
        final String sort = request.getSort();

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
                .minPrice(request.getPriceMin())
                .maxPrice(request.getPriceMax())
                .minimumRatings(request.getMinimumRatings())
                .page(request.getPage())
                .uiPageSize(request.getUiPageSize())
                .sortBy(sortBy)
                .sortDirection(sortDir)
                .browseWallDate(browseWallDate)
                .excludeOwnerUserId(null)
                .neighborhoodIds(mergedNeighborhoodIds)
                .priceMarketPositions(PriceMarketPosition.asFilter(request.getPriceMarketPositions()));
        if (request.getFlexMonth() != null) {
            builder.flexibleMonth(request.getFlexMonth()).flexibleDays(request.getFlexDays());
        } else {
            final LocalDate from = request.getFrom();
            final LocalDate until = request.getUntil();
            final boolean inverted = from != null && until != null && from.isAfter(until);
            builder.availabilityRange(startOfDay(inverted ? until : from), endOfDay(inverted ? from : until));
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
                .minPrice(priceMin)
                .maxPrice(priceMax)
                .minimumRatings(rating)
                .sortBy(sortBy)
                .sortDirection(sortDir)
                .prioritizeRefundPending(true)
                .build();
    }

    /** The first day a rider could pick a car up: the public browse shows only the cars with some day from it on. */
    private LocalDate publicBrowseMinBookableWallDate() {
        return LocalDate.ofInstant(
                Instant.now(clock).plus(reservationTimingPolicy.getPickupLeadHours(), ChronoUnit.HOURS),
                AppTimezone.WALL_ZONE);
    }

    private static Instant startOfDay(final LocalDate day) {
        return day == null ? null : day.atStartOfDay(AppTimezone.WALL_ZONE).toInstant();
    }

    /** Exclusive: the start of the next day. */
    private static Instant endOfDay(final LocalDate day) {
        return day == null ? null : startOfDay(day.plusDays(1));
    }

    /** An asked neighborhood that does not exist stays in the filter: no car is there. */
    private List<Long> mergeNeighborhoodIdsForSearch(
            final String query, final List<Long> explicitNeighborhoodIds) {
        final LinkedHashSet<Long> merged = new LinkedHashSet<>();
        if (explicitNeighborhoodIds != null) {
            merged.addAll(explicitNeighborhoodIds);
        }
        if (query != null && !query.isBlank()) {
            merged.addAll(NeighborhoodNameMatcher.idsMatchingFuzzyTokens(
                    query.trim(),
                    locationService.findAllNeighborhoods(),
                    NEIGHBORHOOD_MAX_TYPOS,
                    NEIGHBORHOOD_MIN_TOKEN_LENGTH));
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
