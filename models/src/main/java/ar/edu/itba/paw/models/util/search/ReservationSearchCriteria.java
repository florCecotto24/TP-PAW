package ar.edu.itba.paw.models.util.search;

import java.math.BigDecimal;
import java.util.List;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/**
 * Immutable filters and paging for the reservation card lists of a rider, of an owner or of the whole platform
 * (status, vehicle facets, price, rating, sort).
 *
 * Paging, vehicle facets, price range, rating bands and sort are normalized by {@link BaseSearchCriteria}; this
 * class adds the reservation scope: participant ids, car id, statuses and free-text query. Built through
 * {@link Builder}, as its sibling criteria are: every property is optional, and fifteen positional arguments were
 * easy to swap at a call site.
 */
public final class ReservationSearchCriteria extends BaseSearchCriteria {

    private final Long ownerId;
    private final Long riderId;
    private final Long carId;
    private final List<Reservation.Status> statusFilters;
    private final String textQuery;

    private ReservationSearchCriteria(final Builder b) {
        super(b.page, b.pageSize, b.carTypes, b.transmissions, b.powertrains,
                b.minPrice, b.maxPrice, b.ratingBands, b.sortBy, b.sortDirection);
        this.ownerId = b.ownerId;
        this.riderId = b.riderId;
        this.carId = b.carId;
        this.statusFilters = b.statusFilters == null ? List.of() : List.copyOf(b.statusFilters);
        this.textQuery = b.textQuery != null && !b.textQuery.isBlank() ? b.textQuery.trim() : null;
    }

    /** Starts criteria with no filter, on the first page, newest first. */
    public static Builder builder() {
        return new Builder();
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public Long getRiderId() {
        return riderId;
    }

    public Long getCarId() {
        return carId;
    }

    public List<Reservation.Status> getStatusFilters() {
        return statusFilters;
    }

    public String getTextQuery() {
        return textQuery;
    }

    /**
     * Fluent builder for {@link ReservationSearchCriteria}. A property left unset, set to {@code null} or to an
     * empty list does not filter.
     */
    public static final class Builder {
        private Long ownerId;
        private Long riderId;
        private Long carId;
        private int page;
        private int pageSize;
        private List<Reservation.Status> statusFilters;
        private String textQuery;
        private List<String> carTypes;
        private List<String> transmissions;
        private List<String> powertrains;
        private BigDecimal minPrice;
        private BigDecimal maxPrice;
        private List<String> ratingBands;
        private String sortBy = "date";
        private String sortDirection = "desc";

        private Builder() {
        }

        public Builder ownerId(final Long ownerId) {
            this.ownerId = ownerId;
            return this;
        }

        public Builder riderId(final Long riderId) {
            this.riderId = riderId;
            return this;
        }

        public Builder carId(final Long carId) {
            this.carId = carId;
            return this;
        }

        public Builder page(final int page) {
            this.page = page;
            return this;
        }

        public Builder pageSize(final int pageSize) {
            this.pageSize = pageSize;
            return this;
        }

        public Builder statusFilters(final List<Reservation.Status> statusFilters) {
            this.statusFilters = statusFilters;
            return this;
        }

        public Builder textQuery(final String textQuery) {
            this.textQuery = textQuery;
            return this;
        }

        public Builder carTypes(final List<String> carTypes) {
            this.carTypes = carTypes;
            return this;
        }

        public Builder transmissions(final List<String> transmissions) {
            this.transmissions = transmissions;
            return this;
        }

        public Builder powertrains(final List<String> powertrains) {
            this.powertrains = powertrains;
            return this;
        }

        public Builder minPrice(final BigDecimal minPrice) {
            this.minPrice = minPrice;
            return this;
        }

        public Builder maxPrice(final BigDecimal maxPrice) {
            this.maxPrice = maxPrice;
            return this;
        }

        public Builder ratingBands(final List<String> ratingBands) {
            this.ratingBands = ratingBands;
            return this;
        }

        public Builder sortBy(final String sortBy) {
            this.sortBy = sortBy;
            return this;
        }

        public Builder sortDirection(final String sortDirection) {
            this.sortDirection = sortDirection;
            return this;
        }

        public ReservationSearchCriteria build() {
            return new ReservationSearchCriteria(this);
        }
    }
}
