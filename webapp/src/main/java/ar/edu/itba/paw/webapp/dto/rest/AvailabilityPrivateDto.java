package ar.edu.itba.paw.webapp.dto.rest;

import javax.ws.rs.core.UriInfo;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import ar.edu.itba.paw.models.domain.car.CarAvailability;
import ar.edu.itba.paw.webapp.support.CarRestEnums;

/**
 * Private availability period ({@code application/vnd.paw.availability.private.v1+json}), for the owner of
 * the car, admins and the rider who paid a reservation priced with it: the public representation plus the
 * street number of the pickup point, which is often the owner's home, and the kind: a withdrawn row is only
 * readable here.
 */
public final class AvailabilityPrivateDto {

    @JsonUnwrapped
    private AvailabilityDto availability;
    private String startPointNumber;
    private String kind;

    private AvailabilityPrivateDto() {
    }

    public static AvailabilityPrivateDto from(final CarAvailability availability, final UriInfo uriInfo) {
        final AvailabilityPrivateDto dto = new AvailabilityPrivateDto();
        dto.availability = AvailabilityDto.fromPublic(availability, uriInfo);
        dto.startPointNumber = availability.getStartPointNumber().orElse(null);
        dto.kind = CarRestEnums.toRestName(availability.getKind());
        return dto;
    }

    public AvailabilityDto getAvailability() {
        return availability;
    }

    public String getStartPointNumber() {
        return startPointNumber;
    }

    public String getKind() {
        return kind;
    }
}
