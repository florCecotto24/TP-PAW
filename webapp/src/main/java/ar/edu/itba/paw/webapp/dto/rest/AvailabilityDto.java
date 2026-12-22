package ar.edu.itba.paw.webapp.dto.rest;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.AvailabilityPeriod;
import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/**
 * REST availability period ({@code application/vnd.paw.availability.v1+json}): the pickup point without its
 * street number, which only {@link AvailabilityPrivateDto} carries.
 */
public final class AvailabilityDto {

    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private String startDate;
    private String endDate;
    private BigDecimal dayPrice;
    private String startPointStreet;
    private String checkInTime;
    private String checkOutTime;
    private AvailabilityLinksDto links;

    public AvailabilityDto() {
    }

    public static AvailabilityDto fromPublic(final CarAvailability availability, final UriInfo uriInfo) {
        final AvailabilityDto dto = new AvailabilityDto();
        dto.startDate = ISO_DATE.format(availability.getStartInclusive());
        dto.endDate = ISO_DATE.format(availability.getEndInclusive());
        dto.dayPrice = availability.getDayPriceValue();
        dto.startPointStreet = availability.getStartPointStreet();
        dto.checkInTime = availability.getCheckInTime().toString();
        dto.checkOutTime = availability.getCheckOutTime().toString();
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

    public void setStartDate(final String startDate) {
        this.startDate = startDate;
    }

    public String getEndDate() {
        return endDate;
    }

    public void setEndDate(final String endDate) {
        this.endDate = endDate;
    }

    public BigDecimal getDayPrice() {
        return dayPrice;
    }

    public void setDayPrice(final BigDecimal dayPrice) {
        this.dayPrice = dayPrice;
    }

    public String getStartPointStreet() {
        return startPointStreet;
    }

    public void setStartPointStreet(final String startPointStreet) {
        this.startPointStreet = startPointStreet;
    }

    public String getCheckInTime() {
        return checkInTime;
    }

    public void setCheckInTime(final String checkInTime) {
        this.checkInTime = checkInTime;
    }

    public String getCheckOutTime() {
        return checkOutTime;
    }

    public void setCheckOutTime(final String checkOutTime) {
        this.checkOutTime = checkOutTime;
    }

    public AvailabilityLinksDto getLinks() {
        return links;
    }

    public void setLinks(final AvailabilityLinksDto links) {
        this.links = links;
    }
}
