package ar.edu.itba.paw.webapp.validation.reservation;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.reservation.ReservationMessageCreateForm;
import ar.edu.itba.paw.webapp.validation.constraint.reservation.ReservationMessageHasContent;

public final class ReservationMessageHasContentValidator
        implements ConstraintValidator<ReservationMessageHasContent, ReservationMessageCreateForm> {

    @Override
    public boolean isValid(final ReservationMessageCreateForm form, final ConstraintValidatorContext context) {
        if (form != null && (form.isHasAttachment() || (form.getBody() != null && !form.getBody().isBlank()))) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode("body")
                .addConstraintViolation();
        return false;
    }
}
