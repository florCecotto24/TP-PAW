package ar.edu.itba.paw.webapp.validation.car;

import java.util.List;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.support.CarRestEnums;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarStatusList;

public final class ValidCarStatusListValidator implements ConstraintValidator<ValidCarStatusList, List<String>> {

    private final ValidCarStatusValidator delegate = new ValidCarStatusValidator();

    @Override
    public boolean isValid(final List<String> values, final ConstraintValidatorContext context) {
        if (values == null || CarRestEnums.isEveryStatus(values)) {
            return true;
        }
        return values.stream().allMatch(value -> delegate.isValid(value, context));
    }
}
