package ar.edu.itba.paw.webapp.form.car;

import ar.edu.itba.paw.webapp.validation.constraint.car.CarPatchHasField;
import ar.edu.itba.paw.webapp.validation.constraint.car.CarValidationSize;
import ar.edu.itba.paw.webapp.validation.constraint.car.ListingMinimumRentalDays;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarStatus;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidModelUri;
import ar.edu.itba.paw.webapp.validation.constraint.common.NullOrNotBlank;

/** REST body for {@code PATCH /cars/{id}} ({@code CarPatchDto}). */
@CarPatchHasField
public final class CarPatchForm {

    @NullOrNotBlank
    @ValidCarStatus
    private String status;
    @CarValidationSize(kind = CarValidationSize.Kind.DESCRIPTION, messageKey = "validation.description.size")
    private String description;
    @ListingMinimumRentalDays
    private Integer minimumRentalDays;
    /** URN of the catalog model; only a car without a model takes one. */
    @NullOrNotBlank
    @ValidModelUri
    private String modelUri;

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

    public String getModelUri() {
        return modelUri;
    }

    public void setModelUri(final String modelUri) {
        this.modelUri = modelUri;
    }

    public Integer getMinimumRentalDays() {
        return minimumRentalDays;
    }

    public void setMinimumRentalDays(final Integer minimumRentalDays) {
        this.minimumRentalDays = minimumRentalDays;
    }
}
