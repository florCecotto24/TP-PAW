package ar.edu.itba.paw.webapp.dto.rest;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.webapp.support.ReservationRestEnums;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * REST reservation representation ({@code application/vnd.paw.reservation.v1+json}).
 */
public final class ReservationDto {

    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private String startDate;
    private String endDate;
    private String status;
    private BigDecimal totalPrice;
    private Boolean carReturned;
    private String carReturnedAt;
    private String paymentProofDeadlineAt;
    private String refundProofDeadlineAt;
    private Boolean paymentRefundRequired;
    private Boolean hasPaymentReceipt;
    private Boolean hasRefundReceipt;
    private String createdAt;
    private ReservationLinksDto links;

    public ReservationDto() {
    }

    public static Builder builder(
            final Reservation reservation,
            final long ownerId,
            final UriInfo uriInfo) {
        return new Builder(reservation, ownerId, uriInfo);
    }

    public static ReservationDto fromCard(final ReservationCard card, final UriInfo uriInfo) {
        final ReservationDto dto = new ReservationDto();
        dto.startDate = ISO_OFFSET.format(card.getStartDate());
        dto.endDate = ISO_OFFSET.format(card.getEndDate());
        dto.status = ReservationRestEnums.toRestName(card.getStatus());
        dto.totalPrice = card.getTotalPrice();
        dto.links = ReservationLinks.forCard(card, uriInfo);
        return dto;
    }

    public static final class Builder {

        private final Reservation reservation;
        private final long ownerId;
        private final UriInfo uriInfo;
        private boolean hasPaymentReceipt;
        private boolean hasRefundReceipt;
        private Long pickupAvailabilityId;

        private Builder(final Reservation reservation, final long ownerId, final UriInfo uriInfo) {
            this.reservation = reservation;
            this.ownerId = ownerId;
            this.uriInfo = uriInfo;
        }

        public Builder hasPaymentReceipt(final boolean hasPaymentReceipt) {
            this.hasPaymentReceipt = hasPaymentReceipt;
            return this;
        }

        public Builder hasRefundReceipt(final boolean hasRefundReceipt) {
            this.hasRefundReceipt = hasRefundReceipt;
            return this;
        }

        /** The period the reservation was priced with, linked as {@code availability}; {@code null} leaves it out. */
        public Builder pickupAvailabilityId(final Long pickupAvailabilityId) {
            this.pickupAvailabilityId = pickupAvailabilityId;
            return this;
        }

        public ReservationDto build() {
            final ReservationDto dto = new ReservationDto();
            dto.startDate = ISO_OFFSET.format(reservation.getStartDate());
            dto.endDate = ISO_OFFSET.format(reservation.getEndDate());
            dto.status = ReservationRestEnums.toRestName(reservation.getStatus());
            dto.totalPrice = reservation.getTotalPrice();
            dto.carReturned = reservation.isCarReturned();
            dto.carReturnedAt = reservation.getCarReturnedAt()
                    .map(ISO_OFFSET::format)
                    .orElse(null);
            dto.paymentProofDeadlineAt = reservation.getPaymentProofDeadlineAt()
                    .map(ISO_OFFSET::format)
                    .orElse(null);
            dto.refundProofDeadlineAt = reservation.getRefundProofDeadlineAt()
                    .map(ISO_OFFSET::format)
                    .orElse(null);
            dto.paymentRefundRequired = reservation.isPaymentRefundRequired();
            dto.hasPaymentReceipt = hasPaymentReceipt;
            dto.hasRefundReceipt = hasRefundReceipt;
            dto.createdAt = reservation.getCreatedAt() == null
                    ? null
                    : ISO_OFFSET.format(reservation.getCreatedAt());
            dto.links = ReservationLinks.reservation(reservation, ownerId, uriInfo).build();
            if (pickupAvailabilityId != null) {
                dto.links.withAvailability(RestUriUtils.carAvailabilityUri(
                        uriInfo, reservation.getCarId(), pickupAvailabilityId).toString());
            }
            return dto;
        }
    }

    public String getStartDate() {
        return startDate;
    }

    public void setStartDate(final String startDate) {
        this.startDate = startDate;
    }

    public String getEndDate() {
        return endDate;
    }

    public void setEndDate(final String endDate) {
        this.endDate = endDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(final String status) {
        this.status = status;
    }

    public BigDecimal getTotalPrice() {
        return totalPrice;
    }

    public void setTotalPrice(final BigDecimal totalPrice) {
        this.totalPrice = totalPrice;
    }

    public Boolean getCarReturned() {
        return carReturned;
    }

    public void setCarReturned(final Boolean carReturned) {
        this.carReturned = carReturned;
    }

    public String getCarReturnedAt() {
        return carReturnedAt;
    }

    public void setCarReturnedAt(final String carReturnedAt) {
        this.carReturnedAt = carReturnedAt;
    }

    public String getPaymentProofDeadlineAt() {
        return paymentProofDeadlineAt;
    }

    public void setPaymentProofDeadlineAt(final String paymentProofDeadlineAt) {
        this.paymentProofDeadlineAt = paymentProofDeadlineAt;
    }

    public String getRefundProofDeadlineAt() {
        return refundProofDeadlineAt;
    }

    public void setRefundProofDeadlineAt(final String refundProofDeadlineAt) {
        this.refundProofDeadlineAt = refundProofDeadlineAt;
    }

    public Boolean getPaymentRefundRequired() {
        return paymentRefundRequired;
    }

    public void setPaymentRefundRequired(final Boolean paymentRefundRequired) {
        this.paymentRefundRequired = paymentRefundRequired;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(final String createdAt) {
        this.createdAt = createdAt;
    }

    public ReservationLinksDto getLinks() {
        return links;
    }

    public void setLinks(final ReservationLinksDto links) {
        this.links = links;
    }

    public Boolean getHasPaymentReceipt() {
        return hasPaymentReceipt;
    }

    public void setHasPaymentReceipt(final Boolean hasPaymentReceipt) {
        this.hasPaymentReceipt = hasPaymentReceipt;
    }

    public Boolean getHasRefundReceipt() {
        return hasRefundReceipt;
    }

    public void setHasRefundReceipt(final Boolean hasRefundReceipt) {
        this.hasRefundReceipt = hasRefundReceipt;
    }
}
