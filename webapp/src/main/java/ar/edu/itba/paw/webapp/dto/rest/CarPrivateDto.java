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
    private boolean modelValidated;
    private boolean hasInsurance;
    private String createdAt;
    private CarLinksDto links;

    public CarPrivateDto() {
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
        dto.modelValidated = !car.isModelPendingValidation();
        dto.hasInsurance = car.getInsuranceFileId().isPresent();
        dto.createdAt = car.getCreatedAt() == null ? null : ISO_OFFSET.format(car.getCreatedAt());
        dto.links = CarLinks.forCar(car, coverPictureId, uriInfo);
        return dto;
    }

    public String getPlate() {
        return plate;
    }

    public void setPlate(final String plate) {
        this.plate = plate;
    }

    public Integer getYear() {
        return year;
    }

    public void setYear(final Integer year) {
        this.year = year;
    }

    public String getPowertrain() {
        return powertrain;
    }

    public void setPowertrain(final String powertrain) {
        this.powertrain = powertrain;
    }

    public String getTransmission() {
        return transmission;
    }

    public void setTransmission(final String transmission) {
        this.transmission = transmission;
    }

    public String getType() {
        return type;
    }

    public void setType(final String type) {
        this.type = type;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(final String status) {
        this.status = status;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(final String description) {
        this.description = description;
    }

    public int getMinimumRentalDays() {
        return minimumRentalDays;
    }

    public void setMinimumRentalDays(final int minimumRentalDays) {
        this.minimumRentalDays = minimumRentalDays;
    }

    public BigDecimal getRatingAvg() {
        return ratingAvg;
    }

    public void setRatingAvg(final BigDecimal ratingAvg) {
        this.ratingAvg = ratingAvg;
    }

    public String getBrandName() {
        return brandName;
    }

    public void setBrandName(final String brandName) {
        this.brandName = brandName;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(final String modelName) {
        this.modelName = modelName;
    }

    public boolean isModelValidated() {
        return modelValidated;
    }

    public void setModelValidated(final boolean modelValidated) {
        this.modelValidated = modelValidated;
    }

    public boolean getHasInsurance() {
        return hasInsurance;
    }

    public void setHasInsurance(final boolean hasInsurance) {
        this.hasInsurance = hasInsurance;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(final String createdAt) {
        this.createdAt = createdAt;
    }

    public CarLinksDto getLinks() {
        return links;
    }

    public void setLinks(final CarLinksDto links) {
        this.links = links;
    }
}
