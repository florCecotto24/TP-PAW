package ar.edu.itba.paw.webapp.validation.car;

import java.util.Set;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.car.CarListQueryForm;
import ar.edu.itba.paw.webapp.validation.constraint.car.SupportedCarListFilters;

/** One violation for each filter left over, on the name of its query param. */
public final class SupportedCarListFiltersValidator
        implements ConstraintValidator<SupportedCarListFilters, CarListQueryForm> {

    @Override
    public boolean isValid(final CarListQueryForm form, final ConstraintValidatorContext context) {
        final Set<String> unsupported = form.unsupportedFilters();
        context.disableDefaultConstraintViolation();
        unsupported.forEach(filter -> context
                .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode(filter)
                .addConstraintViolation());
        return unsupported.isEmpty();
    }
}
