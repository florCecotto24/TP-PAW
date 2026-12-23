package ar.edu.itba.paw.webapp.validation.reservation;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.support.RestReservationSortMapper;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ValidReservationSort;

public final class ValidReservationSortValidator implements ConstraintValidator<ValidReservationSort, String> {

    @Override
    public boolean isValid(final String value, final ConstraintValidatorContext context) {
        return RestReservationSortMapper.isKnown(value);
    }
}
