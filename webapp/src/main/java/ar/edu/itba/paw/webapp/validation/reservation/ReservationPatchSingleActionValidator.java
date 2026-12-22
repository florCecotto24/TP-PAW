package ar.edu.itba.paw.webapp.validation.reservation;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.reservation.ReservationPatchForm;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ReservationPatchSingleAction;

/** Counts the actions a PATCH body asks for; a blank field is not one (its own constraint rejects it). */
public final class ReservationPatchSingleActionValidator
        implements ConstraintValidator<ReservationPatchSingleAction, ReservationPatchForm> {

    @Override
    public boolean isValid(final ReservationPatchForm form, final ConstraintValidatorContext context) {
        if (form == null) {
            return true;
        }
        int actions = 0;
        if (isPresent(form.getStatus())) {
            actions++;
        }
        if (form.getCarReturned() != null) {
            actions++;
        }
        if (isPresent(form.getStartDate()) || isPresent(form.getEndDate())) {
            actions++;
        }
        return actions <= 1;
    }

    private static boolean isPresent(final String value) {
        return value != null && !value.isBlank();
    }
}
