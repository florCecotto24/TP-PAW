package ar.edu.itba.paw.webapp.validation.reservation;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.reservation.ReservationReviewSubmitForm;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ValidReviewRating;

public final class ValidReviewRatingValidator
        implements ConstraintValidator<ValidReviewRating, ReservationReviewSubmitForm> {

    private int min;
    private int max;

    @Override
    public void initialize(final ValidReviewRating constraint) {
        this.min = constraint.min();
        this.max = constraint.max();
    }

    @Override
    public boolean isValid(final ReservationReviewSubmitForm form, final ConstraintValidatorContext context) {
        if (form == null) {
            return false;
        }
        final Integer rating = form.getRating();
        if (rating != null && rating >= min && rating <= max) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("rating")
                .addConstraintViolation();
        return false;
    }
}
