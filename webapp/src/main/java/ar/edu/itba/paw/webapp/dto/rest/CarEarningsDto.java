package ar.edu.itba.paw.webapp.dto.rest;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.dto.reservation.CarEarningsSummary;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * REST representation of a single car's earnings and reservation metrics
 * ({@code application/vnd.paw.car.earnings.v1+json}).
 */
public final class CarEarningsDto {

    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final BigDecimal totalEarnings;
    private final BigDecimal pendingEarnings;
    private final long totalDaysRented;
    private final long reservationsThisMonth;
    private final long totalReservations;
    private final String nextReservationDate;
    private final StatusCounts reservationsByStatus;
    private final CarEarningsLinksDto links;

    private CarEarningsDto(
            final BigDecimal totalEarnings,
            final BigDecimal pendingEarnings,
            final long totalDaysRented,
            final long reservationsThisMonth,
            final long totalReservations,
            final String nextReservationDate,
            final StatusCounts reservationsByStatus,
            final CarEarningsLinksDto links) {
        this.totalEarnings = totalEarnings;
        this.pendingEarnings = pendingEarnings;
        this.totalDaysRented = totalDaysRented;
        this.reservationsThisMonth = reservationsThisMonth;
        this.totalReservations = totalReservations;
        this.nextReservationDate = nextReservationDate;
        this.reservationsByStatus = reservationsByStatus;
        this.links = links;
    }

    public static CarEarningsDto from(
            final CarEarningsSummary summary, final long carId, final UriInfo uriInfo) {
        final String nextDate = summary.getNextReservationDate()
                .map(ISO_OFFSET::format)
                .orElse(null);
        final StatusCounts counts = StatusCounts.of(
                summary.getPendingReservations(),
                summary.getAcceptedReservations(),
                summary.getStartedReservations(),
                summary.getFinishedReservations(),
                summary.getCancelledReservations());
        final CarEarningsLinksDto links = CarEarningsLinksDto.of(
                RestUriUtils.carEarningsUri(uriInfo, carId).toString(),
                RestUriUtils.carUri(uriInfo, carId).toString());
        return new CarEarningsDto(
                summary.getTotalEarnings(),
                summary.getPendingEarnings(),
                summary.getTotalDaysRented(),
                summary.getReservationsThisMonth(),
                summary.getTotalReservations(),
                nextDate,
                counts,
                links);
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

    public long getTotalReservations() {
        return totalReservations;
    }

    public String getNextReservationDate() {
        return nextReservationDate;
    }

    public StatusCounts getReservationsByStatus() {
        return reservationsByStatus;
    }

    public CarEarningsLinksDto getLinks() {
        return links;
    }

    public static final class StatusCounts {

        private final long pending;
        private final long accepted;
        private final long started;
        private final long finished;
        private final long cancelled;

        private StatusCounts(
                final long pending,
                final long accepted,
                final long started,
                final long finished,
                final long cancelled) {
            this.pending = pending;
            this.accepted = accepted;
            this.started = started;
            this.finished = finished;
            this.cancelled = cancelled;
        }

        public static StatusCounts of(
                final long pending,
                final long accepted,
                final long started,
                final long finished,
                final long cancelled) {
            return new StatusCounts(pending, accepted, started, finished, cancelled);
        }

        public long getPending() {
            return pending;
        }

        public long getAccepted() {
            return accepted;
        }

        public long getStarted() {
            return started;
        }

        public long getFinished() {
            return finished;
        }

        public long getCancelled() {
            return cancelled;
        }
    }
}
