package ar.edu.itba.paw.models.domain.car;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import javax.persistence.AttributeConverter;
import javax.persistence.Column;
import javax.persistence.Convert;
import javax.persistence.Converter;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.OneToOne;
import javax.persistence.SequenceGenerator;
import javax.persistence.Table;
import javax.persistence.Version;

import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.internal.EntityEquality;
import ar.edu.itba.paw.models.domain.user.User;

/** Vehicle inventory row: owner, plate, car-model FK, category enums, lifecycle status, description, timestamps and rating cache. */
@Entity
@Table(name = "cars")
public class Car {
    public enum Type {
        SEDAN, HATCHBACK, SUV, COUPE, CONVERTIBLE, WAGON, VAN, PICKUP
    }

    public enum Powertrain {
        GASOLINE, DIESEL, ELECTRIC, HYBRID, CNG
    }

    public enum Transmission {
        MANUAL, AUTOMATIC, SEMI_AUTOMATIC;
    }

    /**
     * Lifecycle status of a car:
     * 
     *   {@code ACTIVE}: published with everything it needs; the nightly sweep moves one left without bookable days to
     *   {@code UNAVAILABLE}.
     *   {@code PAUSED}: paused by the owner; reversible.
     *   {@code ADMIN_PAUSED}: paused by an admin; only admins may un-pause.
     *   {@code LACK_DOC}: lacks something it needs to be {@code ACTIVE} (owner CBU, identity file, insurance, model or
     *   photo); not bookable until completed.
     *   {@code UNAVAILABLE}: no remaining bookable availability dates.
     *   {@code DEACTIVATED}: definitive removal by the owner; irreversible.
     *
     */
    public enum Status {
        ACTIVE,
        PAUSED,
        ADMIN_PAUSED,
        LACK_DOC,
        UNAVAILABLE,
        DEACTIVATED
    }

    @Converter
    public static class StatusConverter implements AttributeConverter<Status, String> {
        @Override
        public String convertToDatabaseColumn(final Status attribute) {
            return attribute == null ? null : attribute.name().toLowerCase(Locale.ROOT);
        }
        @Override
        public Status convertToEntityAttribute(final String dbData) {
            return dbData == null ? null : Status.valueOf(dbData.toUpperCase(Locale.ROOT));
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "cars_id_seq")
    @SequenceGenerator(name = "cars_id_seq", sequenceName = "cars_id_seq", allocationSize = 1)
    private long id;

    /** Optimistic lock: an update based on a stale copy fails instead of overwriting a concurrent change. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(nullable = false, length = 50)
    private String plate;

    @Column(name = "manufacture_year")
    private Integer year;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private Powertrain powertrain;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private Transmission transmission;

    @Convert(converter = StatusConverter.class)
    @Column(nullable = false, length = 40)
    private Status status;

    @Convert(converter = StatusConverter.class)
    @Column(name = "status_before_admin_pause", length = 40)
    private Status statusBeforeAdminPause;

    @Column(length = 200)
    private String description;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "rating_avg", precision = 4, scale = 2)
    private BigDecimal ratingAvg;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "model_id")
    private CarModel carModel;

    @Column(name = "minimum_rental_days", nullable = false)
    private int minimumRentalDays = 1;

    @OneToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "insurance_file_id", unique = true)
    private StoredFile insuranceFile;

    /* package */ Car() {
        // For Hibernate
    }

    private Car(final Builder b) {
        this.id = b.id;
        this.owner = b.owner;
        this.plate = b.plate;
        this.year = b.year;
        this.powertrain = b.powertrain;
        this.transmission = b.transmission;
        this.status = b.status;
        this.description = b.description;
        this.createdAt = b.createdAt;
        this.updatedAt = b.updatedAt;
        this.ratingAvg = b.ratingAvg;
        this.minimumRentalDays = b.minimumRentalDays;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private long id;
        private User owner;
        private String plate;
        private Integer year;
        private Powertrain powertrain;
        private Transmission transmission;
        private Status status;
        private String description;
        private OffsetDateTime createdAt;
        private OffsetDateTime updatedAt;
        private BigDecimal ratingAvg;
        private int minimumRentalDays = 1;

        public Builder id(final long id) {
            this.id = id;
            return this;
        }

        public Builder owner(final User owner) {
            this.owner = owner;
            return this;
        }

        public Builder plate(final String plate) {
            this.plate = plate;
            return this;
        }

        public Builder year(final Integer year) {
            this.year = year;
            return this;
        }

        public Builder powertrain(final Powertrain powertrain) {
            this.powertrain = powertrain;
            return this;
        }

        public Builder transmission(final Transmission transmission) {
            this.transmission = transmission;
            return this;
        }

        public Builder status(final Status status) {
            this.status = status;
            return this;
        }

        public Builder description(final String description) {
            this.description = description;
            return this;
        }

        public Builder createdAt(final OffsetDateTime createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public Builder updatedAt(final OffsetDateTime updatedAt) {
            this.updatedAt = updatedAt;
            return this;
        }

        public Builder ratingAvg(final BigDecimal ratingAvg) {
            this.ratingAvg = ratingAvg;
            return this;
        }

        public Builder minimumRentalDays(final int minimumRentalDays) {
            this.minimumRentalDays = minimumRentalDays;
            return this;
        }

        public Car build() {
            Objects.requireNonNull(owner, "owner");
            Objects.requireNonNull(plate, "plate");
            Objects.requireNonNull(powertrain, "powertrain");
            Objects.requireNonNull(transmission, "transmission");
            if (status == null) {
                status = Status.ACTIVE;
            }
            final OffsetDateTime now = OffsetDateTime.now();
            if (createdAt == null) {
                createdAt = now;
            }
            if (updatedAt == null) {
                updatedAt = createdAt;
            }
            return new Car(this);
        }
    }

    public long getId() {
        return id;
    }

    public User getOwner() {
        return owner;
    }

    /** Convenience accessor — returns {@code owner.getId()}. */
    public long getOwnerId() {
        return owner.getId();
    }

    public String getPlate() {
        return plate;
    }

    /**
     * Returns the brand name from the linked {@link CarModel}, or {@code null} when no catalog
     * model has been assigned yet.
     */
    public String getBrand() {
        return carModel != null ? carModel.getBrand().getName() : null;
    }

    /**
     * Returns the model name from the linked {@link CarModel}, or {@code null} when no catalog
     * model has been assigned yet.
     */
    public String getModel() {
        return carModel != null ? carModel.getName() : null;
    }

    /**
     * Returns the body type from the linked {@link CarModel}, or {@code null} when no catalog
     * model has been assigned yet. The body type lives only in the catalog model.
     */
    public Type getType() {
        return carModel != null ? carModel.getType() : null;
    }

    /** Optional manufacture year (1886 .. current year), empty when not provided by the owner. */
    public Optional<Integer> getYear() {
        return Optional.ofNullable(year);
    }

    public void setYear(final Integer year) {
        this.year = year;
    }

    public Powertrain getPowertrain() {
        return powertrain;
    }

    public Transmission getTransmission() {
        return transmission;
    }

    public Status getStatus() {
        return status;
    }

    public Optional<String> getDescription() {
        return Optional.ofNullable(description).filter(s -> !s.isBlank());
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public Optional<BigDecimal> getRatingAvg() {
        return Optional.ofNullable(ratingAvg);
    }

    public void setStatus(final Status status) {
        this.status = status;
    }

    /**
     * The status an admin pause interrupted. Releasing the pause clears it, so it is empty for a car no admin has
     * paused, or one paused before the status was kept; a car deactivated while paused keeps it.
     */
    public Optional<Status> getStatusBeforeAdminPause() {
        return Optional.ofNullable(statusBeforeAdminPause);
    }

    /** Pauses the car on behalf of an admin, keeping the status it had. */
    public void pauseByAdmin() {
        this.statusBeforeAdminPause = status;
        this.status = Status.ADMIN_PAUSED;
    }

    /** Ends the admin pause and leaves the car in {@code next}. */
    public void releaseAdminPause(final Status next) {
        this.statusBeforeAdminPause = null;
        this.status = next;
    }

    public void setDescription(final String description) {
        this.description = description;
    }

    public void setUpdatedAt(final OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public void setRatingAvg(final BigDecimal ratingAvg) {
        this.ratingAvg = ratingAvg;
    }

    public Optional<CarModel> getCarModel() {
        return Optional.ofNullable(carModel);
    }

    /**
     * Returns {@code true} when the linked catalog model exists but has not yet been validated by an
     * admin (i.e. it was created on the fly through the publish-car flow). The car may still be
     * {@link Status#ACTIVE} if all other documents are present; this flag signals that it will not
     * appear in public search, nor have bookable days, until the model is approved.
     */
    public boolean isModelPendingValidation() {
        return carModel != null && !carModel.isValidated();
    }

    /** Whether a new reservation may be made for this car: it is active and its catalog model is approved. */
    public boolean isBookable() {
        return status == Status.ACTIVE && !isModelPendingValidation();
    }

    /** Whether anyone may see this car: it is active and its owner is not blocked. */
    public boolean isPubliclyListed() {
        return status == Status.ACTIVE && !owner.isBlocked();
    }

    public boolean isOwnedBy(final long userId) {
        return getOwnerId() == userId;
    }

    public void setCarModel(final CarModel carModel) {
        this.carModel = carModel;
    }

    public Optional<StoredFile> getInsuranceFile() {
        return Optional.ofNullable(insuranceFile);
    }

    /** Convenience accessor — returns the insurance file id, or empty if no file is set. */
    public Optional<Long> getInsuranceFileId() {
        return insuranceFile == null ? Optional.empty() : Optional.of(insuranceFile.getId());
    }

    public void setInsuranceFile(final StoredFile insuranceFile) {
        this.insuranceFile = insuranceFile;
    }

    public int getMinimumRentalDays() {
        return minimumRentalDays;
    }

    public void setMinimumRentalDays(final int minimumRentalDays) {
        this.minimumRentalDays = minimumRentalDays;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Car)) {
            return false;
        }
        return EntityEquality.equalsByLongId(getId(), ((Car) o).getId());
    }

    @Override
    public int hashCode() {
        return EntityEquality.hashByLongId(getId());
    }

    @Override
    public String toString() {
        return "Car{" +
                "id=" + id +
                ", ownerId=" + (owner != null ? owner.getId() : "null") +
                ", status=" + status +
                ", createdAt=" + createdAt +
                ", updatedAt=" + updatedAt +
                ", ratingAvg=" + Objects.toString(ratingAvg) +
                '}';
    }
}
