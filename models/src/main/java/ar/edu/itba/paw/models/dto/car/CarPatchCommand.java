package ar.edu.itba.paw.models.dto.car;

import ar.edu.itba.paw.models.domain.car.Car;

/**
 * Partial car update for {@code PATCH /cars/{id}}: a status transition, the description and the minimum
 * rental days. Only non-null properties are applied.
 */
public final class CarPatchCommand {

    private final Car.Status status;
    private final String description;
    private final Integer minimumRentalDays;

    private CarPatchCommand(final Builder builder) {
        this.status = builder.status;
        this.description = builder.description;
        this.minimumRentalDays = builder.minimumRentalDays;
    }

    public Car.Status getStatus() {
        return status;
    }

    public String getDescription() {
        return description;
    }

    public Integer getMinimumRentalDays() {
        return minimumRentalDays;
    }

    /** Whether the body edits the listing itself, which the owner and an admin may do. */
    public boolean hasListingFields() {
        return description != null || minimumRentalDays != null;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private Car.Status status;
        private String description;
        private Integer minimumRentalDays;

        public Builder status(final Car.Status value) {
            this.status = value;
            return this;
        }

        public Builder description(final String value) {
            this.description = value;
            return this;
        }

        public Builder minimumRentalDays(final Integer value) {
            this.minimumRentalDays = value;
            return this;
        }

        public CarPatchCommand build() {
            return new CarPatchCommand(this);
        }
    }
}
