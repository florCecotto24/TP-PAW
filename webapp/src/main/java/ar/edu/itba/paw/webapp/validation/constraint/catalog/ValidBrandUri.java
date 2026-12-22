package ar.edu.itba.paw.webapp.validation.constraint.catalog;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.catalog.ValidBrandUriValidator;

/** URN of a catalog brand ({@code /brands/{id}}); whether the brand exists is not checked. */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidBrandUriValidator.class)
public @interface ValidBrandUri {

    String message() default "{validation.brandUri.invalid}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
