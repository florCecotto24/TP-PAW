package ar.edu.itba.paw.webapp.validation.reservation;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.reservation.ReservationListQueryForm;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.SingleReservationListParty;

/** The violation goes on {@code owner}, the query param to drop. */
public final class SingleReservationListPartyValidator
        implements ConstraintValidator<SingleReservationListParty, ReservationListQueryForm> {

    @Override
    public boolean isValid(final ReservationListQueryForm form, final ConstraintValidatorContext context) {
        if (isBlank(form.getRider()) || isBlank(form.getOwner())) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("owner")
                .addConstraintViolation();
        return false;
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }
}
