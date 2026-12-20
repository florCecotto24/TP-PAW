package ar.edu.itba.paw.webapp.validation.user;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserPatchPasswordCompanions;

public final class UserPatchPasswordCompanionsValidator
        implements ConstraintValidator<UserPatchPasswordCompanions, UserPatchForm> {

    @Override
    public boolean isValid(final UserPatchForm form, final ConstraintValidatorContext context) {
        if (form == null || form.getPassword() != null) {
            return true;
        }
        final boolean currentPasswordAlone = form.getCurrentPassword() != null;
        final boolean passwordConfirmAlone = form.getPasswordConfirm() != null;
        if (!currentPasswordAlone && !passwordConfirmAlone) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        if (currentPasswordAlone) {
            reject(context, "currentPassword");
        }
        if (passwordConfirmAlone) {
            reject(context, "passwordConfirm");
        }
        return false;
    }

    private static void reject(final ConstraintValidatorContext context, final String field) {
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode(field)
                .addConstraintViolation();
    }
}
