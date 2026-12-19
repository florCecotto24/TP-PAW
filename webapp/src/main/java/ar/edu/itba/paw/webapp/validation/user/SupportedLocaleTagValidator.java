package ar.edu.itba.paw.webapp.validation.user;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.models.util.rules.SupportedLocales;
import ar.edu.itba.paw.webapp.validation.constraint.user.SupportedLocaleTag;

public final class SupportedLocaleTagValidator implements ConstraintValidator<SupportedLocaleTag, String> {

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        return value == null || SupportedLocales.parse(value).isPresent();
    }
}
