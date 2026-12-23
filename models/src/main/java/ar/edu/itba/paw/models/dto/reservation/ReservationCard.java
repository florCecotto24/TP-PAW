package ar.edu.itba.paw.models.dto.reservation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/**
 * Reservation with its car, its participants, frozen total, UTC dates and refund state for "my reservations" hub
 * queries.
 */
public final class ReservationCard {

    private final long reservationId;
    private final long carId;
    private final long riderId;
    private final long ownerId;
    private final BigDecimal totalPrice;
    private final long coverPictureId;
    private final OffsetDateTime startDate;
    private final OffsetDateTime endDate;
    private final Reservation.Status status;
    private final boolean paymentRefundRequired;
    private final boolean refundReceiptUploaded;

    public ReservationCard(
            final long reservationId,
            final long carId,
            final long riderId,
            final long ownerId,
            final BigDecimal totalPrice,
            final long coverPictureId,
            final OffsetDateTime startDate,
            final OffsetDateTime endDate,
            final Reservation.Status status,
            final boolean paymentRefundRequired,
            final boolean refundReceiptUploaded) {
        this.reservationId = reservationId;
        this.carId = carId;
        this.riderId = riderId;
        this.ownerId = ownerId;
        this.totalPrice = totalPrice;
        this.coverPictureId = coverPictureId;
        this.startDate = startDate;
        this.endDate = endDate;
        this.status = status;
        this.paymentRefundRequired = paymentRefundRequired;
        this.refundReceiptUploaded = refundReceiptUploaded;
    }

    public long getReservationId() {
        return reservationId;
    }

    public long getCarId() {
        return carId;
    }

    public long getRiderId() {
        return riderId;
    }

    public long getOwnerId() {
        return ownerId;
    }

    public BigDecimal getTotalPrice() {
        return totalPrice;
    }

    public long getCoverPictureId() {
        return coverPictureId;
    }

    public OffsetDateTime getStartDate() {
        return startDate;
    }

    public OffsetDateTime getEndDate() {
        return endDate;
    }

    public Reservation.Status getStatus() {
        return status;
    }

    public boolean isPaymentRefundRequired() {
        return paymentRefundRequired;
    }

    public boolean hasRefundReceipt() {
        return refundReceiptUploaded;
    }
}
