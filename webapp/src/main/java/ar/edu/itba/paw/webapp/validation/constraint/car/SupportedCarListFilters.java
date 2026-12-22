package ar.edu.itba.paw.webapp.validation.constraint.car;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.car.SupportedCarListFiltersValidator;

/** Every filter of the request is one that the listing it asks for applies. */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = SupportedCarListFiltersValidator.class)
public @interface SupportedCarListFilters {

    String message() default "{validation.carSearch.filter.unsupported}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
