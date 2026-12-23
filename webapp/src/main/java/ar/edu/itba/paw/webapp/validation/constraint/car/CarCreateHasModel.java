package ar.edu.itba.paw.webapp.validation.constraint.car;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.car.CarCreateHasModelValidator;

/**
 * Without a {@code modelUri}, the body names the brand, the model and the type; each missing one is its own error.
 * With a {@code modelUri}, none of the three may come; each one that does is its own error.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = CarCreateHasModelValidator.class)
public @interface CarCreateHasModel {

    String message() default "{validation.model.notBlank}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
