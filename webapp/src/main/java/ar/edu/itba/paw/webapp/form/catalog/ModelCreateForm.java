package ar.edu.itba.paw.webapp.form.catalog;

import javax.validation.constraints.NotBlank;

import ar.edu.itba.paw.webapp.validation.constraint.car.CarValidationSize;
import ar.edu.itba.paw.webapp.validation.constraint.car.CarValidationSize.Kind;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarType;
import ar.edu.itba.paw.webapp.validation.constraint.catalog.ValidBrandUri;

/** Body for {@code POST /models} ({@code openapi.yaml} {@code ModelCreateDto}): the brand comes as a URN. */
public final class ModelCreateForm {

    @NotBlank(message = "{validation.brand.notBlank}")
    @ValidBrandUri
    private String brand;

    @NotBlank(message = "{validation.model.notBlank}")
    @CarValidationSize(kind = Kind.MODEL, messageKey = "validation.model.size")
    private String name = "";

    @NotBlank(message = "{validation.type.notNull}")
    @ValidCarType
    private String type = "";

    public String getBrand() {
        return brand;
    }

    public void setBrand(final String brand) {
        this.brand = brand;
    }

    public String getName() {
        return name;
    }

    public void setName(final String name) {
        this.name = name != null ? name : "";
    }

    public String getType() {
        return type;
    }

    public void setType(final String type) {
        this.type = type != null ? type : "";
    }
}
