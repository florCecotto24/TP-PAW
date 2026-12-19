package ar.edu.itba.paw.webapp.validation.constraint.user;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.user.UserPatchPasswordCompanionsValidator;

/** {@code currentPassword} and {@code passwordConfirm} only come with a {@code password}. */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = UserPatchPasswordCompanionsValidator.class)
public @interface UserPatchPasswordCompanions {

    String message() default "{validation.user.patch.passwordMissing}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
