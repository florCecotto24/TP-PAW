package ar.edu.itba.paw.webapp.support;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

import javax.ws.rs.core.GenericEntity;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.dto.car.BookableSegmentProjection;
import ar.edu.itba.paw.services.car.CarAvailabilityService;
import ar.edu.itba.paw.webapp.api.common.PaginationLinks;
import ar.edu.itba.paw.webapp.dto.rest.BookableSegmentDto;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

/** REST representation for {@code GET /cars/{id}/bookable-segments}. */
@Component
public final class BookableSegmentRepresentationSupport {

    private final CarAvailabilityService carAvailabilityService;
    private final CarResourceAccess carResourceAccess;

    @Autowired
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
        carResourceAccess.requireViewableCar(carId, viewer);
        final LocalDate fromDay = WallDateParams.parse(from);
        final LocalDate untilDay = WallDateParams.parse(until);
        final List<BookableSegmentProjection> segments = offered
                ? carAvailabilityService.getOfferedSegmentsByCar(carId, fromDay, untilDay)
                : carAvailabilityService.getBookableSegmentsForRiderDatePickerByCar(carId, fromDay, untilDay);
        final List<BookableSegmentDto> dtos = segments.stream()
                .map(segment -> BookableSegmentDto.from(segment, uriInfo))
                .collect(Collectors.toList());
        if (dtos.isEmpty()) {
            return Response.noContent().build();
        }
        return Response.ok(new GenericEntity<List<BookableSegmentDto>>(dtos) {})
                .header(PaginationLinks.TOTAL_COUNT_HEADER, dtos.size())
                .build();
    }
}
