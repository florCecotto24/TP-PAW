package ar.edu.itba.paw.models.dto.car;

import java.math.BigDecimal;

import ar.edu.itba.paw.models.domain.car.Car;

/**
 * Car teaser projected from {@code cars} and the latest listing data: identity, cover image,
 * lowest day price (when published), status, average rating and (optionally) the owner id used
 * by views to hide the "favorite" heart on own cars.
 */
public final class CarCard {

    private final long carId;
    /** Brand and model are {@code null} when an admin rejected the car's catalog model. */
    private final String brand;
    private final String model;
    /** Catalog ids of the brand and the model, {@code null} along with their names. */
    private final Long brandId;
    private final Long modelId;
    private final long coverPictureId;
    private final BigDecimal dayPrice;
    private final Car.Status status;
    private final BigDecimal ratingAvg;
    /** True when the car's catalog model was created on the fly and has not yet been validated by an admin. */
    private final boolean modelPendingValidation;
    private final int minimumRentalDays;
    /** Optional manufacture year; {@code null} when the owner did not set one. */
    private final Integer year;
    /** Optional: the user that owns the car. Used by views to hide the favorite heart on own cars. */
    private final Long ownerId;

    private CarCard(final Builder b) {
        this.carId = b.carId;
        this.brand = b.brand;
        this.model = b.model;
        this.brandId = b.brandId;
        this.modelId = b.modelId;
        this.coverPictureId = b.coverPictureId;
        this.dayPrice = b.dayPrice;
        this.status = b.status;
        this.ratingAvg = b.ratingAvg;
        this.modelPendingValidation = b.modelPendingValidation;
        this.minimumRentalDays = b.minimumRentalDays;
        this.year = b.year;
        this.ownerId = b.ownerId;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Builder for {@link CarCard} (Effective Java, Item 2: avoids the telescoping-constructor smell
     * for the many optional fields — cover image, day price, status, rating, owner id, minimum
     * rental days). Everything but {@code carId} has a sensible default ({@code coverPictureId=0L}, {@code
     * minimumRentalDays=1}, nulls or {@code false}).
     */
    public static final class Builder {
        private long carId;
        private String brand;
        private String model;
        private Long brandId;
        private Long modelId;
        /** {@code 0L} means "no cover image". */
        private long coverPictureId;
        private BigDecimal dayPrice;
        private Car.Status status;
        private BigDecimal ratingAvg;
        private boolean modelPendingValidation;
        private int minimumRentalDays = 1;
        private Integer year;
        private Long ownerId;

        public Builder carId(final long carId) {
            this.carId = carId;
            return this;
        }

        public Builder brand(final String brand) {
            this.brand = brand;
            return this;
        }

        public Builder model(final String model) {
            this.model = model;
            return this;
        }

        public Builder brandId(final Long brandId) {
            this.brandId = brandId;
            return this;
        }

        public Builder modelId(final Long modelId) {
            this.modelId = modelId;
            return this;
        }

        public Builder coverPictureId(final long coverPictureId) {
            this.coverPictureId = coverPictureId;
            return this;
        }

        public Builder dayPrice(final BigDecimal dayPrice) {
            this.dayPrice = dayPrice;
            return this;
        }

        public Builder status(final Car.Status status) {
            this.status = status;
            return this;
        }

        public Builder ratingAvg(final BigDecimal ratingAvg) {
            this.ratingAvg = ratingAvg;
            return this;
        }

        public Builder modelPendingValidation(final boolean modelPendingValidation) {
            this.modelPendingValidation = modelPendingValidation;
            return this;
        }

        public Builder minimumRentalDays(final int minimumRentalDays) {
            this.minimumRentalDays = minimumRentalDays;
            return this;
        }

        public Builder year(final Integer year) {
            this.year = year;
            return this;
        }

        public Builder ownerId(final Long ownerId) {
            this.ownerId = ownerId;
            return this;
        }

        public CarCard build() {
            return new CarCard(this);
        }
    }

    public long getCarId() {
        return carId;
    }

    public String getBrand() {
        return brand;
    }

    public String getModel() {
        return model;
    }

    public Long getBrandId() {
        return brandId;
    }

    public Long getModelId() {
        return modelId;
    }

    public long getCoverPictureId() {
        return coverPictureId;
    }

    public BigDecimal getDayPrice() {
        return dayPrice;
    }

    public Car.Status getStatus() {
        return status;
    }

    public BigDecimal getRatingAvg() {
        return ratingAvg;
    }

    /** True when the car has a current day price (i.e. at least one offered availability row). */
    public boolean isHasListing() {
        return dayPrice != null;
    }

    public String getStatusKey() {
        return status != null ? status.name() : null;
    }

    /** True when the car's catalog model was created on the fly and has not yet been validated by an admin. */
    public boolean isModelPendingValidation() {
        return modelPendingValidation;
    }

    public int getMinimumRentalDays() {
        return minimumRentalDays;
    }

    /** Manufacture year when known; {@code null} when not provided. */
    public Integer getYear() {
        return year;
    }

    /** Owner user id when known; {@code null} when the producing DAO didn't surface it. */
    public Long getOwnerId() {
        return ownerId;
    }
}
