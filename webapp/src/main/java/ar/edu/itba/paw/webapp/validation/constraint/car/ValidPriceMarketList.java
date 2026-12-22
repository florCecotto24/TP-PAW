package ar.edu.itba.paw.webapp.validation.constraint.car;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.car.ValidPriceMarketListValidator;

/** Every list element must be a valid REST market price band. */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidPriceMarketListValidator.class)
public @interface ValidPriceMarketList {

    String message() default "{validation.priceMarket.unknown}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
