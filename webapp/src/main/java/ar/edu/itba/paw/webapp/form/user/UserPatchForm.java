package ar.edu.itba.paw.webapp.form.user;

import ar.edu.itba.paw.webapp.validation.constraint.common.NullOrNotBlank;
import ar.edu.itba.paw.webapp.validation.constraint.user.OptionalCbu;
import ar.edu.itba.paw.webapp.validation.constraint.user.PhoneNumber;
import ar.edu.itba.paw.webapp.validation.constraint.user.SupportedLocaleTag;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserPatchRequestsAlone;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserPatchHasField;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserPatchPasswordCompanions;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserValidationMaxLength;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidIsoLocalDate;
import ar.edu.itba.paw.webapp.validation.constraint.user.ValidUserRole;
import ar.edu.itba.paw.webapp.validation.constraint.user.UserValidationMaxLength.Kind;

/**
 * Partial update body for {@code PATCH /users/{id}}.
 * OTP credentials travel in {@code Authorization: Basic email:code}, never in the JSON body.
 *
 * <p>Two bodies are requests rather than updates, and need no session: {@code {"password": null}}
 * asks for a password-reset code and {@code {"emailVerified": false}} for a new verification code.
 * Jackson calls a setter for an explicit {@code null} and skips an absent field, so the password
 * setter records that the field was sent.
 */
@UserPatchHasField
@UserPatchRequestsAlone
@UserPatchPasswordCompanions
public final class UserPatchForm {

    @NullOrNotBlank(message = "{profile.forename.required}")
    @UserValidationMaxLength(kind = Kind.DISPLAY_NAME_PART, messageKey = "validation.profile.forename.maxLength")
    private String forename;

    @NullOrNotBlank(message = "{profile.surname.required}")
    @UserValidationMaxLength(kind = Kind.DISPLAY_NAME_PART, messageKey = "validation.profile.surname.maxLength")
    private String surname;

    @PhoneNumber
    private String phoneNumber;
    @ValidIsoLocalDate
    private String birthDate;

    @UserValidationMaxLength(kind = Kind.PROFILE_ABOUT, messageKey = "validation.profile.about.maxLength")
    private String about;

    @OptionalCbu
    private String cbu;
    @SupportedLocaleTag
    private String latestLocale;
    private String password;
    private boolean passwordSent;
    private String passwordConfirm;
    private String currentPassword;
    @NullOrNotBlank(message = "{validation.role.invalid}")
    @ValidUserRole
    private String role;
    private Boolean blocked;
    private Boolean identityValidated;
    private Boolean licenseValidated;
    private Boolean emailVerified;

    public String getForename() {
        return forename;
    }

    public void setForename(final String forename) {
        this.forename = forename;
    }

    public String getSurname() {
        return surname;
    }

    public void setSurname(final String surname) {
        this.surname = surname;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(final String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getBirthDate() {
        return birthDate;
    }

    public void setBirthDate(final String birthDate) {
        this.birthDate = birthDate;
    }

    public String getAbout() {
        return about;
    }

    public void setAbout(final String about) {
        this.about = about;
    }

    public String getCbu() {
        return cbu;
    }

    public void setCbu(final String cbu) {
        this.cbu = cbu;
    }

    public String getLatestLocale() {
        return latestLocale;
    }

    public void setLatestLocale(final String latestLocale) {
        this.latestLocale = latestLocale;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(final String password) {
        this.password = password;
        this.passwordSent = true;
    }

    /** Whether the body had a {@code password} field, even {@code null}. Not a bean property. */
    public boolean hasPasswordField() {
        return passwordSent;
    }

    public String getPasswordConfirm() {
        return passwordConfirm;
    }

    public void setPasswordConfirm(final String passwordConfirm) {
        this.passwordConfirm = passwordConfirm;
    }

    public String getCurrentPassword() {
        return currentPassword;
    }

    public void setCurrentPassword(final String currentPassword) {
        this.currentPassword = currentPassword;
    }

    public String getRole() {
        return role;
    }

    public void setRole(final String role) {
        this.role = role;
    }

    public Boolean getBlocked() {
        return blocked;
    }

    public void setBlocked(final Boolean blocked) {
        this.blocked = blocked;
    }

    public Boolean getIdentityValidated() {
        return identityValidated;
    }

    public void setIdentityValidated(final Boolean identityValidated) {
        this.identityValidated = identityValidated;
    }

    public Boolean getLicenseValidated() {
        return licenseValidated;
    }

    public void setLicenseValidated(final Boolean licenseValidated) {
        this.licenseValidated = licenseValidated;
    }

    public Boolean getEmailVerified() {
        return emailVerified;
    }

    public void setEmailVerified(final Boolean emailVerified) {
        this.emailVerified = emailVerified;
    }

    /**
     * Whether any field other than {@code password} and {@code emailVerified} is set: the two
     * request bodies must come alone.
     */
    public boolean hasFieldsBesidesRequests() {
        return passwordConfirm != null
                || currentPassword != null
                || forename != null
                || surname != null
                || phoneNumber != null
                || birthDate != null
                || about != null
                || cbu != null
                || latestLocale != null
                || role != null
                || blocked != null
                || identityValidated != null
                || licenseValidated != null;
    }

    /** {@code {"password": null}}: asks for a password-reset code. */
    public boolean requestsPasswordReset() {
        return passwordSent && password == null && emailVerified == null && !hasFieldsBesidesRequests();
    }

    /** {@code {"emailVerified": false}}: asks for a new email-verification code. */
    public boolean requestsVerificationCode() {
        return Boolean.FALSE.equals(emailVerified) && !passwordSent && !hasFieldsBesidesRequests();
    }
}
