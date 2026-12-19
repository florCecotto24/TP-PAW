package ar.edu.itba.paw.webapp.form.user;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Null;

import ar.edu.itba.paw.models.security.UserRole;
import ar.edu.itba.paw.webapp.validation.ValidationGroups;
import ar.edu.itba.paw.webapp.validation.constraint.user.NoPunctuation;
import ar.edu.itba.paw.webapp.validation.constraint.user.NotReservedEmailDomain;
import ar.edu.itba.paw.webapp.validation.constraint.user.RegistrationPasswordRules;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserValidationMaxLength.Kind;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserValidationMaxLength;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidUserRole;

/**
 * Body of {@code POST /users}. Without a {@code role}, or with {@code user}, it is a registration and
 * carries the password pair. With {@code admin} it carries no password: the invitee sets their own with
 * a mailed code.
 */
@RegistrationPasswordRules(groups = ValidationGroups.OnRegistration.class)
public final class UserCreateForm implements RegistrationPasswordConfirmFields {

    @NotBlank(
            message = "{register.forename.required}",
            groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    @UserValidationMaxLength(
            kind = Kind.DISPLAY_NAME_PART,
            messageKey = "validation.registration.forename.maxLength",
            groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    @NoPunctuation(groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    private String forename = "";

    @NotBlank(
            message = "{register.surname.required}",
            groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    @UserValidationMaxLength(
            kind = Kind.DISPLAY_NAME_PART,
            messageKey = "validation.registration.surname.maxLength",
            groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    @NoPunctuation(groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    private String surname = "";

    @NotBlank(
            message = "{register.email.required}",
            groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    @Email(
            message = "{register.email.invalid}",
            groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    @NotReservedEmailDomain(
            groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    @UserValidationMaxLength(
            kind = Kind.REGISTRATION_EMAIL,
            messageKey = "validation.registration.email.maxLength",
            groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    private String email = "";

    @NotBlank(message = "{validation.registration.password.required}", groups = ValidationGroups.OnRegistration.class)
    @Null(message = "{validation.createAdmin.password.notAllowed}", groups = ValidationGroups.OnCreateAdminUser.class)
    private String password;

    @NotBlank(message = "{validation.registration.passwordConfirm.required}", groups = ValidationGroups.OnRegistration.class)
    @Null(message = "{validation.createAdmin.password.notAllowed}", groups = ValidationGroups.OnCreateAdminUser.class)
    private String passwordConfirm;

    @ValidUserRole(groups = {ValidationGroups.OnRegistration.class, ValidationGroups.OnCreateAdminUser.class})
    private String role;

    public String getForename() {
        return forename;
    }

    public void setForename(final String forename) {
        this.forename = forename != null ? forename : "";
    }

    public String getSurname() {
        return surname;
    }

    public void setSurname(final String surname) {
        this.surname = surname != null ? surname : "";
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(final String email) {
        this.email = email != null ? email.trim() : "";
    }

    @Override
    public String getPassword() {
        return password;
    }

    public void setPassword(final String password) {
        this.password = password;
    }

    @Override
    public String getPasswordConfirm() {
        return passwordConfirm;
    }

    public void setPasswordConfirm(final String passwordConfirm) {
        this.passwordConfirm = passwordConfirm;
    }

    public String getRole() {
        return role;
    }

    public void setRole(final String role) {
        this.role = role;
    }

    /** Whether the body asks for an admin account. Not a bean property. */
    public boolean requestsAdminRole() {
        return UserRole.fromPersistenceName(role).filter(UserRole.ADMIN::equals).isPresent();
    }
}
