package ar.edu.itba.paw.webapp.validation.car;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.car.AvailabilityCreateForm;
import ar.edu.itba.paw.webapp.validation.constraint.car.AvailabilityPatchHasField;

public final class AvailabilityPatchHasFieldValidator
        implements ConstraintValidator<AvailabilityPatchHasField, AvailabilityCreateForm> {

    @Override
    public boolean isValid(final AvailabilityCreateForm form, final ConstraintValidatorContext context) {
        if (form != null && hasField(form)) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("body")
                .addConstraintViolation();
        return false;
    }

    private static boolean hasField(final AvailabilityCreateForm form) {
        return form.getStartDate() != null
                || form.getEndDate() != null
                || form.getDayPrice() != null
                || form.getStartPointStreet() != null
                || form.getStartPointNumber() != null
                || form.getNeighborhoodUri() != null
                || form.getCheckInTime() != null
                || form.getCheckOutTime() != null;
    }
}
