package ar.edu.itba.paw.webapp.validation.constraint.reservation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.reservation.SingleReservationListPartyValidator;

/** The list is asked for one rider or for one owner, never both at once. */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = SingleReservationListPartyValidator.class)
public @interface SingleReservationListParty {

    String message() default "{validation.reservationList.riderAndOwner}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
