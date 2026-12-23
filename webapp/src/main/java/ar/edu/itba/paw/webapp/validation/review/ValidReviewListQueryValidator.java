package ar.edu.itba.paw.webapp.validation.review;

import java.util.ArrayList;
import java.util.List;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.review.ReviewListQueryForm;
import ar.edu.itba.paw.webapp.validation.constraint.review.ValidReviewListQuery;

public final class ValidReviewListQueryValidator
        implements ConstraintValidator<ValidReviewListQuery, ReviewListQueryForm> {

    @Override
    public boolean isValid(final ReviewListQueryForm form, final ConstraintValidatorContext context) {
        if (form == null) {
            return true;
        }
        final List<String> filters = new ArrayList<>();
        if (form.getCarId() != null) {
            filters.add("car");
        }
        if (form.getRecipientUserId() != null) {
            filters.add("recipient");
        }
        if (form.getReservationId() != null) {
            filters.add("reservation");
        }
        if (form.getRecipientRole() != null && form.getRecipientUserId() == null) {
            filters.add("recipientRole");
        } else if (filters.size() <= 1) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        filters.forEach(filter -> context
                .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode(filter)
                .addConstraintViolation());
        return false;
    }
}
