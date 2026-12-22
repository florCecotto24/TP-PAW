package ar.edu.itba.paw.models.dto.car;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Partial update of an availability period, for {@code PATCH /cars/{id}/availabilities/{availabilityId}}: only
 * the non-null properties change, the others keep the value the period has when the edit is applied.
 */
public final class AvailabilityPatchCommand {

    private final LocalDate startDate;
    private final LocalDate endDate;
    private final BigDecimal dayPrice;
    private final String startPointStreet;
    private final String startPointNumber;
    private final Long neighborhoodId;
    private final LocalTime checkInTime;
    private final LocalTime checkOutTime;

    private AvailabilityPatchCommand(final Builder builder) {
        this.startDate = builder.startDate;
        this.endDate = builder.endDate;
        this.dayPrice = builder.dayPrice;
        this.startPointStreet = builder.startPointStreet;
        this.startPointNumber = builder.startPointNumber;
        this.neighborhoodId = builder.neighborhoodId;
        this.checkInTime = builder.checkInTime;
        this.checkOutTime = builder.checkOutTime;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getEndDate() {
        return endDate;
    }

    public BigDecimal getDayPrice() {
        return dayPrice;
    }

    public String getStartPointStreet() {
        return startPointStreet;
    }

    public String getStartPointNumber() {
        return startPointNumber;
    }

    public Long getNeighborhoodId() {
        return neighborhoodId;
    }

    public LocalTime getCheckInTime() {
        return checkInTime;
    }

    public LocalTime getCheckOutTime() {
        return checkOutTime;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private LocalDate startDate;
        private LocalDate endDate;
        private BigDecimal dayPrice;
        private String startPointStreet;
        private String startPointNumber;
        private Long neighborhoodId;
        private LocalTime checkInTime;
        private LocalTime checkOutTime;

        public Builder startDate(final LocalDate value) {
            this.startDate = value;
            return this;
        }

        public Builder endDate(final LocalDate value) {
            this.endDate = value;
            return this;
        }

        public Builder dayPrice(final BigDecimal value) {
            this.dayPrice = value;
            return this;
        }

        public Builder startPointStreet(final String value) {
            this.startPointStreet = value;
            return this;
        }

        public Builder startPointNumber(final String value) {
            this.startPointNumber = value;
            return this;
        }

        public Builder neighborhoodId(final Long value) {
            this.neighborhoodId = value;
            return this;
        }

        public Builder checkInTime(final LocalTime value) {
            this.checkInTime = value;
            return this;
        }

        public Builder checkOutTime(final LocalTime value) {
            this.checkOutTime = value;
            return this;
        }

        public AvailabilityPatchCommand build() {
            return new AvailabilityPatchCommand(this);
        }
    }
}
