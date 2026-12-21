package ar.edu.itba.paw.webapp.support;

import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.reservation.CarEarningsSummary;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.reservation.ReservationLifecycleSchedulerService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CarEarningsDto;

/**
 * HTTP binding for {@code GET /cars/{id}/earnings}. Access control runs on the controller via
 * {@code @PreAuthorize} on {@link CarResourceAccess#canViewEarningsById}.
 */
@Component
public final class CarEarningsHttpSupport {

    private final CarService carService;
    private final ReservationLifecycleSchedulerService schedulerService;

    @Autowired
    public CarEarningsHttpSupport(
            final CarService carService,
            final ReservationLifecycleSchedulerService schedulerService) {
        this.carService = carService;
        this.schedulerService = schedulerService;
    }

    public Response getEarnings(final long carId, final UriInfo uriInfo) {
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new CarNotFoundException(carId));
        final CarEarningsSummary summary = schedulerService.getCarEarningsSummary(car);
        return Response.ok(CarEarningsDto.from(summary, carId, uriInfo), VndMediaType.CAR_EARNINGS_V1_JSON)
                .build();
    }
}
