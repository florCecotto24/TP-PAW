package ar.edu.itba.paw.webapp.dto.rest;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.webapp.support.CarRestEnums;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * REST availability period ({@code application/vnd.paw.availability.v1+json}): the pickup point without its
 * street number, which only {@link AvailabilityPrivateDto} carries. The kind tells a withdrawal, which only the
 * owner and admins can read, from an offered period.
 */
public final class AvailabilityDto {

    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private String startDate;
    private String endDate;
    private BigDecimal dayPrice;
    private String startPointStreet;
    private String checkInTime;
    private String checkOutTime;
    private String kind;
    private AvailabilityLinksDto links;

    private AvailabilityDto() {
    }

    public static AvailabilityDto fromPublic(final CarAvailability availability, final UriInfo uriInfo) {
        final AvailabilityDto dto = new AvailabilityDto();
        dto.startDate = ISO_DATE.format(availability.getStartInclusive());
        dto.endDate = ISO_DATE.format(availability.getEndInclusive());
        dto.dayPrice = availability.getDayPriceValue();
        dto.startPointStreet = availability.getStartPointStreet();
        dto.checkInTime = availability.getCheckInTime().toString();
        dto.checkOutTime = availability.getCheckOutTime().toString();
        dto.kind = CarRestEnums.toRestName(availability.getKind());
        final long carId = availability.getCarId();
        dto.links = AvailabilityLinksDto.ofSelf(
                        RestUriUtils.carAvailabilityUri(uriInfo, carId, availability.getId()).toString())
                .withCar(RestUriUtils.carUri(uriInfo, carId).toString());
        availability.getNeighborhoodId()
                .map(id -> RestUriUtils.neighborhoodUri(uriInfo, id).toString())
                .ifPresent(uri -> dto.links.withNeighborhood(uri));
        return dto;
    }

    public String getStartDate() {
        return startDate;
    }

    public String getEndDate() {
        return endDate;
    }

    public BigDecimal getDayPrice() {
        return dayPrice;
    }

    public String getStartPointStreet() {
        return startPointStreet;
    }

    public String getCheckInTime() {
        return checkInTime;
    }

    public String getCheckOutTime() {
        return checkOutTime;
    }

    public String getKind() {
        return kind;
    }

    public AvailabilityLinksDto getLinks() {
        return links;
    }
}
