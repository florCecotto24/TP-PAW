package ar.edu.itba.paw.webapp.validation.car;

import java.util.List;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.exception.UnknownEnumValueException;
import ar.edu.itba.paw.webapp.support.CarRestEnums;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidMinimumRatingList;

public final class ValidMinimumRatingListValidator implements ConstraintValidator<ValidMinimumRatingList, List<String>> {

    @Override
    public boolean isValid(final List<String> values, final ConstraintValidatorContext context) {
        if (values == null) {
            return true;
        }
        try {
            values.forEach(CarRestEnums::parseMinimumRating);
            return true;
        } catch (final UnknownEnumValueException ex) {
            return false;
        }
    }
}
