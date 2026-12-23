package ar.edu.itba.paw.webapp.validation.reservation;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.policy.ReviewValidationPolicy;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ValidReviewComment;

@Component
public final class ValidReviewCommentValidator implements ConstraintValidator<ValidReviewComment, String> {

    private final ReviewValidationPolicy reviewValidationPolicy;

    private final MessageSource messageSource;

    @Autowired
    public ValidReviewCommentValidator(
            final ReviewValidationPolicy reviewValidationPolicy, final MessageSource messageSource) {
        this.reviewValidationPolicy = reviewValidationPolicy;
        this.messageSource = messageSource;
    }

    @Override
    public boolean isValid(final String comment, final ConstraintValidatorContext context) {
        if (comment == null) {
            return true;
        }
        final int maxLength = reviewValidationPolicy.getCommentMaxLength();
        if (comment.trim().length() <= maxLength) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        final String message = messageSource.getMessage(
                "validation.review.comment.tooLong", new Object[] {maxLength}, LocaleContextHolder.getLocale());
        context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        return false;
    }
}
