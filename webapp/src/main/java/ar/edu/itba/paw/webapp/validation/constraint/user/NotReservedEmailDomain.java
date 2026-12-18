package ar.edu.itba.paw.webapp.validation.constraint.user;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.user.NotReservedEmailDomainValidator;

/**
 * Rejects addresses in the reserved {@code .invalid} domain, which deleted accounts use
 * ({@link ar.edu.itba.paw.models.util.format.DeletedAccountEmails}). Without it, someone could register
 * {@code deleted-<id>@invalid} first and make the deletion of user {@code id} fail.
 */
@Documented
@Constraint(validatedBy = NotReservedEmailDomainValidator.class)
@Target({ElementType.METHOD, ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
public @interface NotReservedEmailDomain {
    String message() default "{register.email.invalid}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
