package ar.edu.itba.paw.webapp.validation.constraint.car;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.car.ValidCarListRangesValidator;

/** The prices of a car search go from the lowest to the highest, its dates are searchable, and its flexible days fit in the month. */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidCarListRangesValidator.class)
public @interface ValidCarListRanges {

    String message() default "{validation.carSearch.prices.order}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
