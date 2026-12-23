package ar.edu.itba.paw.webapp.validation.reservation;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.reservation.ReservationListQueryForm;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ValidReservationPriceRange;

public final class ValidReservationPriceRangeValidator
        implements ConstraintValidator<ValidReservationPriceRange, ReservationListQueryForm> {

    @Override
    public boolean isValid(final ReservationListQueryForm form, final ConstraintValidatorContext context) {
        if (form.getPriceMin() == null || form.getPriceMax() == null
                || form.getPriceMin().compareTo(form.getPriceMax()) <= 0) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("priceMax")
                .addConstraintViolation();
        return false;
    }
}
