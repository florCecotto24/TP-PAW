package ar.edu.itba.paw.models.dto.reservation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.Optional;

/**
 * Aggregated earnings and reservation counters for a single car's owner dashboard.
 */
public final class CarEarningsSummary {

    private final BigDecimal totalEarnings;
    private final BigDecimal pendingEarnings;
    private final long totalDaysRented;
    private final long reservationsThisMonth;
    private final OffsetDateTime nextReservationDate;
    private final long pendingReservations;
    private final long acceptedReservations;
    private final long startedReservations;
    private final long finishedReservations;
    private final long cancelledReservations;

    private CarEarningsSummary(final Builder builder) {
        this.totalEarnings = Objects.requireNonNullElse(builder.totalEarnings, BigDecimal.ZERO);
        this.pendingEarnings = Objects.requireNonNullElse(builder.pendingEarnings, BigDecimal.ZERO);
        this.totalDaysRented = builder.totalDaysRented;
        this.reservationsThisMonth = builder.reservationsThisMonth;
        this.nextReservationDate = builder.nextReservationDate;
        this.pendingReservations = builder.pendingReservations;
        this.acceptedReservations = builder.acceptedReservations;
        this.startedReservations = builder.startedReservations;
        this.finishedReservations = builder.finishedReservations;
        this.cancelledReservations = builder.cancelledReservations;
    }

    public static Builder builder() {
        return new Builder();
    }

    public BigDecimal getTotalEarnings() {
        return totalEarnings;
    }

    public BigDecimal getPendingEarnings() {
        return pendingEarnings;
    }

    public long getTotalDaysRented() {
        return totalDaysRented;
    }

    public long getReservationsThisMonth() {
        return reservationsThisMonth;
    }

    public Optional<OffsetDateTime> getNextReservationDate() {
        return Optional.ofNullable(nextReservationDate);
    }

    public long getPendingReservations() {
        return pendingReservations;
    }

    public long getAcceptedReservations() {
        return acceptedReservations;
    }

    public long getStartedReservations() {
        return startedReservations;
    }

    public long getFinishedReservations() {
        return finishedReservations;
    }

    public long getCancelledReservations() {
        return cancelledReservations;
    }

    public long getTotalReservations() {
        return pendingReservations
                + acceptedReservations
                + startedReservations
                + finishedReservations
                + cancelledReservations;
    }

    public static final class Builder {

        private BigDecimal totalEarnings = BigDecimal.ZERO;
        private BigDecimal pendingEarnings = BigDecimal.ZERO;
        private long totalDaysRented;
        private long reservationsThisMonth;
        private OffsetDateTime nextReservationDate;
        private long pendingReservations;
        private long acceptedReservations;
        private long startedReservations;
        private long finishedReservations;
        private long cancelledReservations;

        private Builder() {
        }

        public Builder totalEarnings(final BigDecimal totalEarnings) {
            this.totalEarnings = totalEarnings;
            return this;
        }

        public Builder pendingEarnings(final BigDecimal pendingEarnings) {
            this.pendingEarnings = pendingEarnings;
            return this;
        }

        public Builder totalDaysRented(final long totalDaysRented) {
            this.totalDaysRented = totalDaysRented;
            return this;
        }

        public Builder reservationsThisMonth(final long reservationsThisMonth) {
            this.reservationsThisMonth = reservationsThisMonth;
            return this;
        }

        public Builder nextReservationDate(final OffsetDateTime nextReservationDate) {
            this.nextReservationDate = nextReservationDate;
            return this;
        }

        public Builder pendingReservations(final long pendingReservations) {
            this.pendingReservations = pendingReservations;
            return this;
        }

        public Builder acceptedReservations(final long acceptedReservations) {
            this.acceptedReservations = acceptedReservations;
            return this;
        }

        public Builder startedReservations(final long startedReservations) {
            this.startedReservations = startedReservations;
            return this;
        }

        public Builder finishedReservations(final long finishedReservations) {
            this.finishedReservations = finishedReservations;
            return this;
        }

        public Builder cancelledReservations(final long cancelledReservations) {
            this.cancelledReservations = cancelledReservations;
            return this;
        }

        public CarEarningsSummary build() {
            return new CarEarningsSummary(this);
        }
    }
}
