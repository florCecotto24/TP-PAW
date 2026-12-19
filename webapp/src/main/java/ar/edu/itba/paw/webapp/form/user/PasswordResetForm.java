package ar.edu.itba.paw.webapp.form.user;

import javax.validation.constraints.NotBlank;

import ar.edu.itba.paw.webapp.validation.ValidationGroups;
import ar.edu.itba.paw.webapp.validation.constraint.user.RegistrationPasswordRules;

/** New password and confirmation for the reset by code. */
@RegistrationPasswordRules(groups = ValidationGroups.OnPasswordReset.class)
public final class PasswordResetForm implements RegistrationPasswordConfirmFields {

    @NotBlank(message = "{validation.registration.password.required}", groups = ValidationGroups.OnPasswordReset.class)
    private String password = "";

    @NotBlank(message = "{validation.registration.passwordConfirm.required}", groups = ValidationGroups.OnPasswordReset.class)
    private String passwordConfirm = "";

    @Override
    public String getPassword() {
        return password;
    }

    public void setPassword(final String password) {
        this.password = password != null ? password : "";
    }

    @Override
    public String getPasswordConfirm() {
        return passwordConfirm;
    }

    public void setPasswordConfirm(final String passwordConfirm) {
        this.passwordConfirm = passwordConfirm != null ? passwordConfirm : "";
    }
}
