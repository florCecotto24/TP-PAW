package ar.edu.itba.paw.webapp.validation.user;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidUserRole;

public final class ValidUserRoleValidator implements ConstraintValidator<ValidUserRole, String> {

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        return value == null || value.isBlank() || UserRole.fromPersistenceName(value).isPresent();
    }
}
