package ar.edu.itba.paw.webapp.support;

import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.dto.reservation.CarEarningsSummary;
import ar.edu.itba.paw.services.reservation.ReservationLifecycleSchedulerService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.CarEarningsDto;

/**
 * HTTP binding for {@code GET /cars/{id}/earnings}. Access control runs on the controller via
 * {@code @PreAuthorize} on {@link CarResourceAccess#isOwnerOrAdminById}.
 */
@Component
public final class CarEarningsHttpSupport {

    private final ReservationLifecycleSchedulerService schedulerService;

    @Autowired
    public CarEarningsHttpSupport(final ReservationLifecycleSchedulerService schedulerService) {
        this.schedulerService = schedulerService;
    }

    public Response getEarnings(final long carId, final UriInfo uriInfo) {
        final CarEarningsSummary summary = schedulerService.getCarEarningsSummary(carId);
        return Response.ok(CarEarningsDto.from(summary, carId, uriInfo), VndMediaType.CAR_EARNINGS_V1_JSON)
                .build();
    }
}
