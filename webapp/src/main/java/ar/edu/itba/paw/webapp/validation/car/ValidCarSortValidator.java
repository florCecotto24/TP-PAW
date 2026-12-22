package ar.edu.itba.paw.webapp.validation.car;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.support.RestCarSortMapper;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarSort;

public final class ValidCarSortValidator implements ConstraintValidator<ValidCarSort, String> {

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        return RestCarSortMapper.isKnown(value);
    }
}
