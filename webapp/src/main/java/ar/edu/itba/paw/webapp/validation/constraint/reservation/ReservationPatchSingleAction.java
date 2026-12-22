package ar.edu.itba.paw.webapp.validation.constraint.reservation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.reservation.ReservationPatchSingleActionValidator;

/** A reservation PATCH does one thing: change the status, mark the car returned or move the dates. */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ReservationPatchSingleActionValidator.class)
public @interface ReservationPatchSingleAction {

    String message() default "{validation.reservation.patch.singleAction}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
