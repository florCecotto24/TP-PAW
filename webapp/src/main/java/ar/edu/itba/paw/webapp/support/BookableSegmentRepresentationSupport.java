package ar.edu.itba.paw.webapp.support;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;
import ar.edu.itba.paw.services.car.CarAvailabilityService;
import ar.edu.itba.paw.webapp.dto.rest.BookableSegmentDto;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/** REST representation for {@code GET /cars/{id}/bookable-segments}. */
@Component
public final class BookableSegmentRepresentationSupport {

    private final CarAvailabilityService carAvailabilityService;
    private final CarResourceAccess carResourceAccess;

    public BookableSegmentRepresentationSupport(
            final CarAvailabilityService carAvailabilityService,
            final CarResourceAccess carResourceAccess) {
        this.carAvailabilityService = carAvailabilityService;
        this.carResourceAccess = carResourceAccess;
    }

    public Response listBookableSegments(
            final long carId,
            final String from,
            final String until,
            final boolean offered,
            final RydenUserDetails viewer,
            final UriInfo uriInfo) {
        final Car car = carResourceAccess.requireViewableCar(carId, viewer);
        final LocalDate fromDay = WallDateParams.parse(from);
        final LocalDate untilDay = WallDateParams.parse(until);
        // Bookable calendar must match POST /reservations: only ACTIVE listings are bookable. The owner's
        // calendar (offered) shows what is published whatever the status of the car.
        if (!offered && car.getStatus() != Car.Status.ACTIVE) {
            return Response.noContent().build();
        }
        final List<BookableSegmentProjection> segments = offered
                ? carAvailabilityService.getOfferedSegmentsByCar(carId, fromDay, untilDay)
                : carAvailabilityService.getBookableSegmentsForRiderDatePickerByCar(
                        carId, fromDay, untilDay, Instant.now());
        final List<BookableSegmentDto> dtos = segments.stream()
                .map(segment -> BookableSegmentDto.from(segment, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return Response.noContent().build();
        }
        return Response.ok(new GenericEntity<List<BookableSegmentDto>>(dtos) {})
                .header("X-Total-Count", dtos.size())
                .build();
    }
}
