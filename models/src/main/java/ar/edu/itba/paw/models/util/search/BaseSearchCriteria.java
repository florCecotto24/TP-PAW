package ar.edu.itba.paw.models.util.search;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;

/**
 * Common immutable filters, paging, and sort shared by all search criteria types.
 *
 * <p>Callers are expected to supply a positive {@code pageSize} (the controller layer reads the
 * page size from its pagination properties and threads it through). A non-positive value is
 * defensively clamped to {@code 1} so the criteria still produces a well-formed SQL window.</p>
 */
public abstract class BaseSearchCriteria {

    private static final int MIN_PAGE_SIZE = 1;

    private final int page;
    private final int pageSize;
    private final List<Car.Type> carTypes;
    private final List<Car.Transmission> transmissions;
    private final List<Car.Powertrain> powertrains;
    private final BigDecimal minPrice;
    private final BigDecimal maxPrice;
    private final MinimumRating minimumRating;
    private final String sortBy;
    private final String sortDirection;

    protected BaseSearchCriteria(
            final int page,
            final int pageSize,
            final List<Car.Type> carTypes,
            final List<Car.Transmission> transmissions,
            final List<Car.Powertrain> powertrains,
            final BigDecimal minPrice,
            final BigDecimal maxPrice,
            final List<MinimumRating> minimumRatings,
            final String sortBy,
            final String sortDirection) {
        this.page = Math.max(0, page);
        this.pageSize = pageSize > 0 ? pageSize : MIN_PAGE_SIZE;
        this.carTypes = distinct(carTypes);
        this.transmissions = distinct(transmissions);
        this.powertrains = distinct(powertrains);
        this.minPrice = minPrice;
        this.maxPrice = maxPrice;
        this.minimumRating = distinct(minimumRatings).stream().min(Comparator.naturalOrder()).orElse(null);
        this.sortBy = sortBy != null ? sortBy : "date";
        this.sortDirection = "asc".equalsIgnoreCase(sortDirection) ? "asc" : "desc";
    }

    public int getPage() {
        return page;
    }

    public int getPageSize() {
        return pageSize;
    }

    public List<Car.Type> getCarTypes() {
        return carTypes;
    }

    public List<Car.Transmission> getTransmissions() {
        return transmissions;
    }

    public List<Car.Powertrain> getPowertrains() {
        return powertrains;
    }

    public BigDecimal getMinPrice() {
        return minPrice;
    }

    public BigDecimal getMaxPrice() {
        return maxPrice;
    }

    /** The least demanding of the ratings asked for: a car that reaches any of them matches. */
    public Optional<MinimumRating> getMinimumRating() {
        return Optional.ofNullable(minimumRating);
    }

    public String getSortBy() {
        return sortBy;
    }

    public String getSortDirection() {
        return sortDirection;
    }

    private static <E> List<E> distinct(final List<E> values) {
        return values == null ? List.of() : values.stream().filter(Objects::nonNull).distinct().toList();
    }
}
