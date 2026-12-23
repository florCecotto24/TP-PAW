package ar.edu.itba.paw.webapp.validation.car;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.car.CarCreateForm;
import ar.edu.itba.paw.webapp.validation.constraint.car.CarCreateHasModel;

public final class CarCreateHasModelValidator implements ConstraintValidator<CarCreateHasModel, CarCreateForm> {

    @Override
    public boolean isValid(final CarCreateForm form, final ConstraintValidatorContext context) {
        if (form == null) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        if (!isBlank(form.getModelUri())) {
            final boolean noBrand = requireBlank(context, "brandName", form.getBrandName());
            final boolean noModel = requireBlank(context, "modelName", form.getModelName());
            final boolean noType = requireBlank(context, "type", form.getType());
            return noBrand && noModel && noType;
        }
        final boolean hasBrand =
                requireNotBlank(context, "brandName", form.getBrandName(), "{validation.brand.notBlank}");
        final boolean hasModel =
                requireNotBlank(context, "modelName", form.getModelName(), "{validation.model.notBlank}");
        final boolean hasType =
                requireNotBlank(context, "type", form.getType(), "{validation.type.notNull}");
        return hasBrand && hasModel && hasType;
    }

    /** The model of {@code modelUri} already has a brand, a name and a type. */
    private static boolean requireBlank(
            final ConstraintValidatorContext context, final String field, final String value) {
        if (isBlank(value)) {
            return true;
        }
        context.buildConstraintViolationWithTemplate("{validation.model.uriOrName}")
                .addPropertyNode(field).addConstraintViolation();
        return false;
    }

    private static boolean requireNotBlank(
            final ConstraintValidatorContext context, final String field, final String value, final String message) {
        if (!isBlank(value)) {
            return true;
        }
        context.buildConstraintViolationWithTemplate(message).addPropertyNode(field).addConstraintViolation();
        return false;
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }
}
