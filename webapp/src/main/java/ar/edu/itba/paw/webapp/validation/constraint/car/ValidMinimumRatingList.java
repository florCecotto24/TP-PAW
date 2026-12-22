package ar.edu.itba.paw.webapp.validation.constraint.car;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.car.ValidMinimumRatingListValidator;

/** Every list element must be a valid REST minimum rating ({@code 3}, {@code 4} or {@code 5} stars). */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidMinimumRatingListValidator.class)
public @interface ValidMinimumRatingList {

    String message() default "{validation.minimumRating.unknown}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
