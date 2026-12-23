package ar.edu.itba.paw.webapp.validation.car;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;
import javax.ws.rs.BadRequestException;

import ar.edu.itba.paw.webapp.support.RestUriPaths;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidModelUri;

public final class ValidModelUriValidator implements ConstraintValidator<ValidModelUri, String> {

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        try {
            RestUriPaths.parseModelUri(value);
            return true;
        } catch (final BadRequestException ex) {
            return false;
        }
    }
}
