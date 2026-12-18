package ar.edu.itba.paw.webapp.validation.user;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

import ar.edu.itba.paw.webapp.form.user.UserPatchForm;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserPatchRequestsAlone;

public final class UserPatchRequestsAloneValidator
        implements ConstraintValidator<UserPatchRequestsAlone, UserPatchForm> {

    @Override
    public boolean isValid(final UserPatchForm form, final ConstraintValidatorContext context) {
        if (form == null) {
            return true;
        }
        final boolean asksForResetCode = form.hasPasswordField() && form.getPassword() == null;
        final boolean mentionsVerification = form.getEmailVerified() != null;
        if (!asksForResetCode && !mentionsVerification) {
            return true;
        }
        return form.requestsPasswordReset() || form.requestsVerificationCode();
    }
}
