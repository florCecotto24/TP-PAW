package ar.edu.itba.paw.models.dto.profile;

import java.time.LocalDate;

import ar.edu.itba.paw.models.security.UserRole;

/**
 * Partial user update fields for {@code PATCH /users/{id}}: the user's own password change, and the profile
 * and admin facets. Only non-null properties are applied.
 */
public final class UserPatchCommand {

    private final String forename;
    private final String surname;
    private final String phoneNumber;
    private final boolean birthDatePresent;
    private final LocalDate birthDate;
    private final String about;
    private final String cbu;
    private final String latestLocale;
    private final UserRole role;
    private final Boolean blocked;
    private final Boolean identityValidated;
    private final Boolean licenseValidated;
    private final String currentPassword;
    private final String newPassword;
    private final String newPasswordConfirm;

    private UserPatchCommand(final Builder builder) {
        this.forename = builder.forename;
        this.surname = builder.surname;
        this.phoneNumber = builder.phoneNumber;
        this.birthDatePresent = builder.birthDatePresent;
        this.birthDate = builder.birthDate;
        this.about = builder.about;
        this.cbu = builder.cbu;
        this.latestLocale = builder.latestLocale;
        this.role = builder.role;
        this.blocked = builder.blocked;
        this.identityValidated = builder.identityValidated;
        this.licenseValidated = builder.licenseValidated;
        this.currentPassword = builder.currentPassword;
        this.newPassword = builder.newPassword;
        this.newPasswordConfirm = builder.newPasswordConfirm;
    }

    public String getForename() {
        return forename;
    }

    public String getSurname() {
        return surname;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public boolean isBirthDatePresent() {
        return birthDatePresent;
    }

    public String getAbout() {
        return about;
    }

    public String getCbu() {
        return cbu;
    }

    public String getLatestLocale() {
        return latestLocale;
    }

    public UserRole getRole() {
        return role;
    }

    public Boolean getBlocked() {
        return blocked;
    }

    public Boolean getIdentityValidated() {
        return identityValidated;
    }

    public Boolean getLicenseValidated() {
        return licenseValidated;
    }

    public String getCurrentPassword() {
        return currentPassword;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public String getNewPasswordConfirm() {
        return newPasswordConfirm;
    }

    public boolean hasPasswordChange() {
        return newPassword != null;
    }

    public boolean hasProfileFields() {
        return forename != null
                || surname != null
                || phoneNumber != null
                || birthDatePresent
                || about != null
                || cbu != null
                || latestLocale != null;
    }

    public boolean hasAdminFields() {
        return role != null
                || blocked != null
                || identityValidated != null
                || licenseValidated != null;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String forename;
        private String surname;
        private String phoneNumber;
        private boolean birthDatePresent;
        private LocalDate birthDate;
        private String about;
        private String cbu;
        private String latestLocale;
        private UserRole role;
        private Boolean blocked;
        private Boolean identityValidated;
        private Boolean licenseValidated;
        private String currentPassword;
        private String newPassword;
        private String newPasswordConfirm;

        public Builder forename(final String value) {
            this.forename = value;
            return this;
        }

        public Builder surname(final String value) {
            this.surname = value;
            return this;
        }

        public Builder phoneNumber(final String value) {
            this.phoneNumber = value;
            return this;
        }

        public Builder birthDate(final LocalDate value) {
            this.birthDatePresent = true;
            this.birthDate = value;
            return this;
        }

        public Builder about(final String value) {
            this.about = value;
            return this;
        }

        public Builder cbu(final String value) {
            this.cbu = value;
            return this;
        }

        public Builder latestLocale(final String value) {
            this.latestLocale = value;
            return this;
        }

        public Builder role(final UserRole value) {
            this.role = value;
            return this;
        }

        public Builder blocked(final Boolean value) {
            this.blocked = value;
            return this;
        }

        public Builder identityValidated(final Boolean value) {
            this.identityValidated = value;
            return this;
        }

        public Builder licenseValidated(final Boolean value) {
            this.licenseValidated = value;
            return this;
        }

        public Builder passwordChange(final String current, final String password, final String passwordConfirm) {
            this.currentPassword = current;
            this.newPassword = password;
            this.newPasswordConfirm = passwordConfirm;
            return this;
        }

        public UserPatchCommand build() {
            return new UserPatchCommand(this);
        }
    }
}
