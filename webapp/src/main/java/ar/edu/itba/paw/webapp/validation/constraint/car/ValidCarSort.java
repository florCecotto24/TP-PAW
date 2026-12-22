package ar.edu.itba.paw.webapp.validation.constraint.car;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.car.ValidCarSortValidator;

/** The value must be a sort of the car lists; absent or blank is the default one. */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidCarSortValidator.class)
public @interface ValidCarSort {

    String message() default "{validation.carSearch.sort.unknown}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
