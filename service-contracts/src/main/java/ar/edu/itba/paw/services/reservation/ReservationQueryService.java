package ar.edu.itba.paw.services.reservation;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.util.search.MinimumRating;
import ar.edu.itba.paw.models.util.search.ReservationSearchCriteria;

/**
 * Read-only reservation lookups by id (with optional participant scoping) and search-criteria sanitisation.
 *
 * The mutating side of the lifecycle lives in {@link ReservationWorkflowService}; the
 * money side in {@link ReservationPaymentService}; the per-car analytics in
 * {@link ReservationLifecycleSchedulerService}.
 */
public interface ReservationQueryService {

    Optional<Reservation> getReservationById(long id);

    Optional<Reservation> getRiderReservationById(long riderId, long reservationId);

    Optional<Reservation> getOwnerReservationById(long ownerId, long reservationId);

    /**
     * Builds {@link ReservationSearchCriteria} from list/search parameters (filters, sort,
     * page index and page size supplied by the caller). Pass {@code carId} to restrict to a
     * single car (owner hub); pass {@code null} for all cars.
     */
    ReservationSearchCriteria buildReservationSearchCriteria(
            Long ownerId,
            Long riderId,
            List<Car.Type> category,
            List<Car.Transmission> transmission,
            List<Car.Powertrain> powertrain,
            BigDecimal priceMin,
            BigDecimal priceMax,
            List<MinimumRating> minimumRatings,
            List<Reservation.Status> statusFilter,
            int page,
            int pageSize,
            String sort,
            String textQuery,
            Long carId);
}
