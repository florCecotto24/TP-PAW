package ar.edu.itba.paw.webapp.dto.rest;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

import javax.ws.rs.core.UriInfo;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.webapp.support.CarRestEnums;

/**
 * Private detail of a car ({@code application/vnd.paw.car.private.v1+json}), for its owner and the admins:
 * the fields of {@link CarDto} plus the licence plate.
 */
public final class CarPrivateDto {

    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private String plate;
    private Integer year;
    private String powertrain;
    private String transmission;
    private String type;
    private String status;
    private String description;
    private int minimumRentalDays;
    private BigDecimal ratingAvg;
    private String brandName;
    private String modelName;
    private boolean hasInsurance;
    private String createdAt;
    private CarLinksDto links;

    private CarPrivateDto() {
    }

    public static CarPrivateDto from(final Car car, final Long coverPictureId, final UriInfo uriInfo) {
        final CarPrivateDto dto = new CarPrivateDto();
        dto.plate = car.getPlate();
        dto.year = car.getYear().orElse(null);
        dto.powertrain = CarRestEnums.toRestName(car.getPowertrain());
        dto.transmission = CarRestEnums.toRestName(car.getTransmission());
        dto.type = car.getCarModel()
                .map(m -> CarRestEnums.toRestName(m.getType()))
                .orElse(null);
        dto.status = CarRestEnums.toRestName(car.getStatus());
        dto.description = car.getDescription().orElse(null);
        dto.minimumRentalDays = car.getMinimumRentalDays();
        dto.ratingAvg = car.getRatingAvg().orElse(null);
        dto.brandName = car.getBrand();
        dto.modelName = car.getModel();
        dto.hasInsurance = car.getInsuranceFileId().isPresent();
        dto.createdAt = car.getCreatedAt() == null ? null : ISO_OFFSET.format(car.getCreatedAt());
        dto.links = CarLinks.forCar(car, coverPictureId, uriInfo);
        return dto;
    }

    public String getPlate() {
        return plate;
    }

    public Integer getYear() {
        return year;
    }

    public String getPowertrain() {
        return powertrain;
    }

    public String getTransmission() {
        return transmission;
    }

    public String getType() {
        return type;
    }

    public String getStatus() {
        return status;
    }

    public String getDescription() {
        return description;
    }

    public int getMinimumRentalDays() {
        return minimumRentalDays;
    }

    public BigDecimal getRatingAvg() {
        return ratingAvg;
    }

    public String getBrandName() {
        return brandName;
    }

    public String getModelName() {
        return modelName;
    }

    public boolean getHasInsurance() {
        return hasInsurance;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public CarLinksDto getLinks() {
        return links;
    }
}
