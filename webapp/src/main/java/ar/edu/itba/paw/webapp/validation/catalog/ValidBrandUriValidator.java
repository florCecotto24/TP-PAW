package ar.edu.itba.paw.webapp.validation.catalog;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;
import javax.ws.rs.BadRequestException;

import ar.edu.itba.paw.webapp.support.RestUriPaths;
import ar.edu.itba.paw.webapp.validation.constraint.catalog.ValidBrandUri;

public final class ValidBrandUriValidator implements ConstraintValidator<ValidBrandUri, String> {

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        try {
            RestUriPaths.parseBrandId(value);
            return true;
        } catch (final BadRequestException ex) {
            return false;
        }
    }
}
