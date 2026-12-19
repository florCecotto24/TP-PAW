package ar.edu.itba.paw.webapp.validation.constraint.user;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import javax.validation.Constraint;
import javax.validation.Payload;

import ar.edu.itba.paw.webapp.validation.user.SupportedLocaleTagValidator;

/** Language tag of a locale in {@link ar.edu.itba.paw.models.util.rules.SupportedLocales} when present. */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = SupportedLocaleTagValidator.class)
public @interface SupportedLocaleTag {

    String message() default "{validation.locale.unsupported}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
