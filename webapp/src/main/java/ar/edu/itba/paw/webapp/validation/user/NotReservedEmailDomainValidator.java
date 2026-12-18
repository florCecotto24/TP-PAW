package ar.edu.itba.paw.webapp.validation.user;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.models.util.format.DeletedAccountEmails;
import ar.edu.itba.paw.webapp.validation.constraint.user.NotReservedEmailDomain;

/** Stateless validator for {@link NotReservedEmailDomain}; {@code null} is left to {@code @NotBlank}. */
public final class NotReservedEmailDomainValidator implements ConstraintValidator<NotReservedEmailDomain, String> {

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        return !DeletedAccountEmails.isReservedDomain(value);
    }
}
