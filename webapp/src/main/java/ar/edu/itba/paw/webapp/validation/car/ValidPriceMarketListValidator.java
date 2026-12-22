package ar.edu.itba.paw.webapp.validation.car;

import java.util.List;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.exception.UnknownEnumValueException;
import ar.edu.itba.paw.webapp.support.CarRestEnums;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidPriceMarketList;

public final class ValidPriceMarketListValidator implements ConstraintValidator<ValidPriceMarketList, List<String>> {

    @Override
    public boolean isValid(final List<String> values, final ConstraintValidatorContext context) {
        if (values == null) {
            return true;
        }
        try {
            values.forEach(CarRestEnums::parsePriceMarketPosition);
            return true;
        } catch (final UnknownEnumValueException ex) {
            return false;
        }
    }
}
