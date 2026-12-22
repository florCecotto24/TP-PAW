package ar.edu.itba.paw.webapp.validation.car;

import java.time.Clock;
import java.time.Year;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.models.util.time.AppTimezone;
import ar.edu.itba.paw.policy.CarValidationPolicy;
import ar.edu.itba.paw.webapp.validation.constraint.car.ValidCarYear;

@Component
public final class ValidCarYearValidator implements ConstraintValidator<ValidCarYear, Integer> {

    private final CarValidationPolicy policy;
    private final MessageSource messageSource;
    private final Clock clock;

    @Autowired
    public ValidCarYearValidator(
            final CarValidationPolicy policy, final MessageSource messageSource, final Clock clock) {
        this.policy = policy;
        this.messageSource = messageSource;
        this.clock = clock;
    }

    @Override
    public boolean isValid(final Integer value, final ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        final int min = policy.getYearMin();
        if (value < min) {
            return reject(context, "validation.year.min", min);
        }
        final int max = Year.now(clock.withZone(AppTimezone.WALL_ZONE)).getValue();
        if (value > max) {
            return reject(context, "validation.year.max", max);
        }
        return true;
    }

    private boolean reject(final ConstraintValidatorContext context, final String messageKey, final int bound) {
        context.disableDefaultConstraintViolation();
        final String message =
                messageSource.getMessage(messageKey, new Object[] { bound }, LocaleContextHolder.getLocale());
        context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        return false;
    }
}
