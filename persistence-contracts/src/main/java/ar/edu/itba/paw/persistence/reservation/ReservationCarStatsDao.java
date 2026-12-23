package ar.edu.itba.paw.persistence.reservation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** Per-car reservation statistics for the owner's car detail: counts by status, revenue, next active date, billable days. */
public interface ReservationCarStatsDao {

    /** Reservations of the car per status; a status without any is absent. */
    Map<Reservation.Status, Long> countCarReservationsByStatus(long ownerId, long carId);

    /** Sum of {@code total_price} for reservations in the given statuses, scoped to a car. */
    BigDecimal sumCarRevenueByStatuses(long ownerId, long carId, Collection<Reservation.Status> statuses);

    /** Count of reservations for a car created within {@code [from, until)}. */
    long countCarReservationsCreatedBetween(long ownerId, long carId, OffsetDateTime from, OffsetDateTime until);

    /** Earliest start_date of an accepted/started reservation on the car strictly after {@code after}. */
    Optional<OffsetDateTime> findCarNextActiveReservationDate(long ownerId, long carId, OffsetDateTime after);

    /**
     * Start/end bounds of finished reservations for analytics (no entity graph).
     * Each element is {@code [startDate, endDate]}.
     */
    List<OffsetDateTime[]> findCarFinishedReservationBounds(long ownerId, long carId);

    /**
     * Sum of wall-zone billable days across finished reservations for the car
     * (same calendar math as pricing {@code BillableDays}).
     */
    long sumCarFinishedBillableDays(long ownerId, long carId);
}
