package ar.edu.itba.paw.webapp.validation.constraint.car;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.car.ValidModelUriValidator;

/**
 * Canonical URN of a catalog model ({@code /brands/{id}/models/{modelId}}); whether the model exists is not checked.
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidModelUriValidator.class)
public @interface ValidModelUri {

    String message() default "{validation.modelUri.invalid}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
