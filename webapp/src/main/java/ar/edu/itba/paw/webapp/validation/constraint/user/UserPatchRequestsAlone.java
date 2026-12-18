package ar.edu.itba.paw.webapp.validation.constraint.user;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.user.UserPatchRequestsAloneValidator;

/**
 * The two code requests of {@code PATCH /users/{id}}, {@code {"password": null}} and
 * {@code {"emailVerified": false}}, come alone; {@code emailVerified} accepts nothing else.
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = UserPatchRequestsAloneValidator.class)
public @interface UserPatchRequestsAlone {

    String message() default "{validation.user.patch.requestAlone}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
