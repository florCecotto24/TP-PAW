package ar.edu.itba.paw.webapp.validation.constraint.car;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.car.ValidCarYearValidator;

/**
 * Model year between the floor of {@link ar.edu.itba.paw.policy.CarValidationPolicy} and the current year. The
 * validator builds the message, {@code validation.year.min} or {@code validation.year.max}, with the bound.
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidCarYearValidator.class)
public @interface ValidCarYear {

    String message() default "{validation.year.max}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
