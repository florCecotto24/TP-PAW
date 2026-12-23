package ar.edu.itba.paw.models.domain.reservation;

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

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.file.StoredFile;
import ar.edu.itba.paw.models.domain.internal.EntityEquality;
import ar.edu.itba.paw.models.domain.user.User;

/**
 * Rental agreement between a rider and a car: UTC interval, money total, payment proof state, and lifecycle status.
 */
@Entity
@Table(name = "reservations")
public class Reservation {

    /**
     * Stored in lowercase with underscores ({@code pending}, {@code cancelled_by_rider}, …).
     * Cancellations somebody made use {@code cancelled_by_*}; automated rules use {@code cancelled_due_to_*}
     * (English {@code due to} reads more naturally than {@code by} when there is no cancelling user).
     * {@link #CANCELLED} remains for reservations cancelled before granular reasons existed.
     * {@link #CANCELLED_BY_ADMIN}: an administrator paused the car, so neither the rider nor the owner cancelled.
     */
    public enum Status {
        PENDING,
        ACCEPTED,
        STARTED,
        CANCELLED,
        CANCELLED_BY_RIDER,
        CANCELLED_BY_OWNER,
        CANCELLED_BY_ADMIN,
        CANCELLED_DUE_TO_MISSING_PAYMENT_PROOF,
        FINISHED;

        /** Canonical lowercase token persisted in {@code reservations.status} and used in status filters. */
        public String dbValue() {
            return name().toLowerCase(Locale.ROOT);
        }

        /**
         * Whether a reservation in this status may owe its rider a refund; it does when the rider had paid. There is
         * no {@code default}: a new status does not compile until it says so here.
         */
        public boolean mayOweRefund() {
            return switch (this) {
                case CANCELLED_BY_RIDER, CANCELLED_BY_OWNER, CANCELLED_BY_ADMIN -> true;
                case PENDING, ACCEPTED, STARTED, CANCELLED, CANCELLED_DUE_TO_MISSING_PAYMENT_PROOF, FINISHED -> false;
            };
        }
    }

    @Converter
    public static class StatusConverter implements AttributeConverter<Status, String> {
        @Override
        public String convertToDatabaseColumn(final Status attribute) {
            return attribute == null ? null : attribute.dbValue();
        }
        @Override
        public Status convertToEntityAttribute(final String dbData) {
            return dbData == null ? null : Status.valueOf(dbData.toUpperCase(Locale.ROOT));
        }
    }

    /**
     * Any terminal cancellation status, the plain {@link Status#CANCELLED} included.
     */
    public static boolean isCancelledStatus(final Status status) {
        if (status == null) {
            return false;
        }
        return switch (status) {
            case CANCELLED, CANCELLED_BY_RIDER, CANCELLED_BY_OWNER, CANCELLED_BY_ADMIN,
                    CANCELLED_DUE_TO_MISSING_PAYMENT_PROOF -> true;
            case PENDING, ACCEPTED, STARTED, FINISHED -> false;
        };
    }

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "reservations_id_seq")
    @SequenceGenerator(name = "reservations_id_seq", sequenceName = "reservations_id_seq", allocationSize = 1)
    private long id;

    /** Optimistic lock: an update based on a stale copy fails instead of overwriting a concurrent change. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rider_id", nullable = false)
    private User rider;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "car_id", nullable = false)
    private Car car;

    @Column(name = "start_date", nullable = false)
    private OffsetDateTime startDate;

    @Column(name = "end_date", nullable = false)
    private OffsetDateTime endDate;

    @Convert(converter = StatusConverter.class)
    @Column(nullable = false, length = 60)
    private Status status;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Column(name = "total_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalPrice;

    @OneToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "payment_receipt_file_id", nullable = true, unique = true)
    private StoredFile paymentReceiptFile;

    @Column(name = "payment_proof_deadline_at")
    private OffsetDateTime paymentProofDeadlineAt;

    @Column(name = "car_returned", nullable = false)
    private boolean carReturned;

    @Column(name = "car_returned_at")
    private OffsetDateTime carReturnedAt;

    @Column(name = "payment_refund_required", nullable = false)
    private boolean paymentRefundRequired;

    @OneToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "payment_refund_receipt_file_id", nullable = true, unique = true)
    private StoredFile paymentRefundReceiptFile;

    @Column(name = "refund_proof_deadline_at")
    private OffsetDateTime refundProofDeadlineAt;

    @Column(name = "return_reminder_email_sent", nullable = false)
    private boolean returnReminderEmailSent;

    @Column(name = "return_checkout_email_sent", nullable = false)
    private boolean returnCheckoutEmailSent;

    @Column(name = "rider_review_invite_email_sent", nullable = false)
    private boolean riderReviewInviteEmailSent;

    @Column(name = "pending_paymentproof_email_sent", nullable = false)
    private boolean pendingPaymentProofEmailSent;

    @Column(name = "pending_refund_email_sent", nullable = false)
    private boolean pendingRefundEmailSent;

    @Column(name = "pickup_reminder_email_sent", nullable = false)
    private boolean pickupReminderEmailSent;

    /* package */ Reservation() {
        // For Hibernate
    }

    private Reservation(final Builder b) {
        this.id = b.id;
        this.rider = b.rider;
        this.car = b.car;
        this.startDate = b.startDate;
        this.endDate = b.endDate;
        this.status = b.status;
        this.createdAt = b.createdAt;
        this.updatedAt = b.updatedAt;
        this.totalPrice = b.totalPrice;
        this.paymentReceiptFile = b.paymentReceiptFile;
        this.paymentProofDeadlineAt = b.paymentProofDeadlineAt;
        this.carReturned = b.carReturned;
        this.carReturnedAt = b.carReturnedAt;
        this.paymentRefundRequired = b.paymentRefundRequired;
        this.paymentRefundReceiptFile = b.paymentRefundReceiptFile;
        this.refundProofDeadlineAt = b.refundProofDeadlineAt;
        this.returnReminderEmailSent = b.returnReminderEmailSent;
        this.returnCheckoutEmailSent = b.returnCheckoutEmailSent;
        this.riderReviewInviteEmailSent = b.riderReviewInviteEmailSent;
        this.pendingPaymentProofEmailSent = b.pendingPaymentProofEmailSent;
        this.pendingRefundEmailSent = b.pendingRefundEmailSent;
        this.pickupReminderEmailSent = b.pickupReminderEmailSent;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private long id;
        private User rider;
        private Car car;
        private OffsetDateTime startDate;
        private OffsetDateTime endDate;
        private Status status;
        private OffsetDateTime createdAt;
        private OffsetDateTime updatedAt;
        private BigDecimal totalPrice;
        private StoredFile paymentReceiptFile;
        private OffsetDateTime paymentProofDeadlineAt;
        private boolean carReturned;
        private OffsetDateTime carReturnedAt;
        private boolean paymentRefundRequired;
        private StoredFile paymentRefundReceiptFile;
        private OffsetDateTime refundProofDeadlineAt;
        private boolean returnReminderEmailSent;
        private boolean returnCheckoutEmailSent;
        private boolean riderReviewInviteEmailSent;
        private boolean pendingPaymentProofEmailSent;
        private boolean pendingRefundEmailSent;
        private boolean pickupReminderEmailSent;

        public Builder id(final long id) {
            this.id = id;
            return this;
        }

        public Builder rider(final User rider) {
            this.rider = rider;
            return this;
        }

        public Builder car(final Car car) {
            this.car = car;
            return this;
        }

        public Builder startDate(final OffsetDateTime startDate) {
            this.startDate = startDate;
            return this;
        }

        public Builder endDate(final OffsetDateTime endDate) {
            this.endDate = endDate;
            return this;
        }

        public Builder status(final Status status) {
            this.status = status;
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

        public Builder totalPrice(final BigDecimal totalPrice) {
            this.totalPrice = totalPrice;
            return this;
        }

        public Builder paymentReceiptFile(final StoredFile paymentReceiptFile) {
            this.paymentReceiptFile = paymentReceiptFile;
            return this;
        }


        public Builder paymentProofDeadlineAt(final OffsetDateTime paymentProofDeadlineAt) {
            this.paymentProofDeadlineAt = paymentProofDeadlineAt;
            return this;
        }

        public Builder carReturned(final boolean carReturned) {
            this.carReturned = carReturned;
            return this;
        }

        public Builder carReturnedAt(final OffsetDateTime carReturnedAt) {
            this.carReturnedAt = carReturnedAt;
            return this;
        }

        public Builder paymentRefundRequired(final boolean paymentRefundRequired) {
            this.paymentRefundRequired = paymentRefundRequired;
            return this;
        }

        public Builder paymentRefundReceiptFile(final StoredFile paymentRefundReceiptFile) {
            this.paymentRefundReceiptFile = paymentRefundReceiptFile;
            return this;
        }

        public Builder refundProofDeadlineAt(final OffsetDateTime refundProofDeadlineAt) {
            this.refundProofDeadlineAt = refundProofDeadlineAt;
            return this;
        }

        public Builder returnReminderEmailSent(final boolean returnReminderEmailSent) {
            this.returnReminderEmailSent = returnReminderEmailSent;
            return this;
        }

        public Builder returnCheckoutEmailSent(final boolean returnCheckoutEmailSent) {
            this.returnCheckoutEmailSent = returnCheckoutEmailSent;
            return this;
        }

        public Builder riderReviewInviteEmailSent(final boolean riderReviewInviteEmailSent) {
            this.riderReviewInviteEmailSent = riderReviewInviteEmailSent;
            return this;
        }

        public Builder pendingPaymentProofEmailSent(final boolean pendingPaymentProofEmailSent) {
            this.pendingPaymentProofEmailSent = pendingPaymentProofEmailSent;
            return this;
        }

        public Builder pendingRefundEmailSent(final boolean pendingRefundEmailSent) {
            this.pendingRefundEmailSent = pendingRefundEmailSent;
            return this;
        }

        public Builder pickupReminderEmailSent(final boolean pickupReminderEmailSent) {
            this.pickupReminderEmailSent = pickupReminderEmailSent;
            return this;
        }

        public Reservation build() {
            Objects.requireNonNull(rider, "rider");
            Objects.requireNonNull(car, "car");
            Objects.requireNonNull(startDate, "startDate");
            Objects.requireNonNull(endDate, "endDate");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(createdAt, "createdAt");
            Objects.requireNonNull(updatedAt, "updatedAt");
            Objects.requireNonNull(totalPrice, "totalPrice");
            return new Reservation(this);
        }
    }

    public long getId() {
        return id;
    }

    public User getRider() {
        return rider;
    }

    /** Convenience accessor — returns {@code rider.getId()}. */
    public long getRiderId() {
        return rider.getId();
    }

    public Car getCar() {
        return car;
    }

    public long getCarId() {
        return car.getId();
    }

    public boolean isRider(final long userId) {
        return getRiderId() == userId;
    }

    /** Whether {@code userId} owns the reserved car. Navigates the car, so it has to be loaded. */
    public boolean isOwner(final long userId) {
        return car.isOwnedBy(userId);
    }

    /** Its rider or the owner of its car: the only users who take part in a reservation. */
    public boolean isParticipant(final long userId) {
        return isRider(userId) || isOwner(userId);
    }

    public OffsetDateTime getStartDate() {
        return startDate;
    }

    public OffsetDateTime getEndDate() {
        return endDate;
    }

    public Status getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public BigDecimal getTotalPrice() {
        return totalPrice;
    }

    public Optional<StoredFile> getPaymentReceiptFile() {
        return Optional.ofNullable(paymentReceiptFile);
    }

    /** Convenience accessor — returns the payment receipt file id, or empty if no file is set. */
    public Optional<Long> getPaymentReceiptFileId() {
        return paymentReceiptFile == null ? Optional.empty() : Optional.of(paymentReceiptFile.getId());
    }

    public Optional<OffsetDateTime> getPaymentProofDeadlineAt() {
        return Optional.ofNullable(paymentProofDeadlineAt);
    }

    public boolean isCarReturned() {
        return carReturned;
    }

    public Optional<OffsetDateTime> getCarReturnedAt() {
        return Optional.ofNullable(carReturnedAt);
    }

    public boolean isPaymentRefundRequired() {
        return paymentRefundRequired;
    }

    public Optional<StoredFile> getPaymentRefundReceiptFile() {
        return Optional.ofNullable(paymentRefundReceiptFile);
    }

    /** Convenience accessor — returns the refund receipt file id, or empty if no file is set. */
    public Optional<Long> getPaymentRefundReceiptFileId() {
        return paymentRefundReceiptFile == null ? Optional.empty() : Optional.of(paymentRefundReceiptFile.getId());
    }

    public Optional<OffsetDateTime> getRefundProofDeadlineAt() {
        return Optional.ofNullable(refundProofDeadlineAt);
    }

    public void setStatus(final Status status) {
        this.status = status;
    }

    public void setUpdatedAt(final OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * Mutates the reservation period start (UTC). Reserved for rider-side editing of unpaid pending
     * reservations; callers must keep {@link #startDate} {@code <} {@link #endDate} consistent.
     */
    public void setStartDate(final OffsetDateTime startDate) {
        this.startDate = startDate;
    }

    /**
     * Mutates the reservation period end (UTC). Reserved for rider-side editing of unpaid pending
     * reservations; callers must keep {@link #startDate} {@code <} {@link #endDate} consistent.
     */
    public void setEndDate(final OffsetDateTime endDate) {
        this.endDate = endDate;
    }

    /**
     * Mutates the total price (ARS). Reserved for rider-side editing of unpaid pending reservations
     * after re-computing the day-by-day pricing plan.
     */
    public void setTotalPrice(final BigDecimal totalPrice) {
        this.totalPrice = totalPrice;
    }

    /**
     * Mutates the payment-proof deadline (UTC). Reserved for rider-side editing of unpaid pending
     * reservations, where the deadline is reset relative to the moment of the edit.
     */
    public void setPaymentProofDeadlineAt(final OffsetDateTime paymentProofDeadlineAt) {
        this.paymentProofDeadlineAt = paymentProofDeadlineAt;
    }

    public void setPaymentReceiptFile(final StoredFile paymentReceiptFile) {
        this.paymentReceiptFile = paymentReceiptFile;
    }

    public void setCarReturned(final boolean carReturned) {
        this.carReturned = carReturned;
    }

    public void setCarReturnedAt(final OffsetDateTime carReturnedAt) {
        this.carReturnedAt = carReturnedAt;
    }

    public void setPaymentRefundRequired(final boolean paymentRefundRequired) {
        this.paymentRefundRequired = paymentRefundRequired;
    }

    public void setPaymentRefundReceiptFile(final StoredFile paymentRefundReceiptFile) {
        this.paymentRefundReceiptFile = paymentRefundReceiptFile;
    }

    public void setRefundProofDeadlineAt(final OffsetDateTime refundProofDeadlineAt) {
        this.refundProofDeadlineAt = refundProofDeadlineAt;
    }

    public void setReturnReminderEmailSent(final boolean returnReminderEmailSent) {
        this.returnReminderEmailSent = returnReminderEmailSent;
    }

    public void setReturnCheckoutEmailSent(final boolean returnCheckoutEmailSent) {
        this.returnCheckoutEmailSent = returnCheckoutEmailSent;
    }

    public void setRiderReviewInviteEmailSent(final boolean riderReviewInviteEmailSent) {
        this.riderReviewInviteEmailSent = riderReviewInviteEmailSent;
    }

    public void setPendingPaymentproofEmailSent(final boolean pendingPaymentProofEmailSent) {
        this.pendingPaymentProofEmailSent = pendingPaymentProofEmailSent;
    }

    public void setPendingRefundEmailSent(final boolean pendingRefundEmailSent) {
        this.pendingRefundEmailSent = pendingRefundEmailSent;
    }

    public void setPickupReminderEmailSent(final boolean pickupReminderEmailSent) {
        this.pickupReminderEmailSent = pickupReminderEmailSent;
    }

    public boolean isReturnReminderEmailSent() {
        return returnReminderEmailSent;
    }

    public boolean isReturnCheckoutEmailSent() {
        return returnCheckoutEmailSent;
    }

    public boolean isRiderReviewInviteEmailSent() {
        return riderReviewInviteEmailSent;
    }

    public boolean isPendingPaymentproofEmailSent() {
        return pendingPaymentProofEmailSent;
    }

    public boolean isPendingRefundEmailSent() {
        return pendingRefundEmailSent;
    }

    public boolean isPickupReminderEmailSent() {
        return pickupReminderEmailSent;
    }

    @Override
    public String toString() {
        return "Reservation{" +
                "id=" + id +
                ", riderId=" + (rider != null ? rider.getId() : "null") +
                ", carId=" + (car != null ? car.getId() : "null") +
                ", startDate=" + startDate +
                ", endDate=" + endDate +
                ", status=" + status +
                ", createdAt=" + createdAt +
                ", updatedAt=" + updatedAt +
                ", totalPrice=" + totalPrice +
                ", carReturned=" + carReturned +
                ", carReturnedAt=" + carReturnedAt +
                '}';
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Reservation)) {
            return false;
        }
        return EntityEquality.equalsByLongId(getId(), ((Reservation) o).getId());
    }

    @Override
    public int hashCode() {
        return EntityEquality.hashByLongId(getId());
    }
}
