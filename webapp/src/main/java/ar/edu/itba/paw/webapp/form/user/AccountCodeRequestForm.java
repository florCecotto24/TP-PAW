package ar.edu.itba.paw.webapp.form.user;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;

/**
 * Body of the two code requests on {@code POST /users}: a password-reset code or a new email-verification
 * code for the account with this address. The answer never tells whether there is one.
 */
public final class AccountCodeRequestForm {

    @NotBlank(message = "{register.email.required}")
    @Email(message = "{register.email.invalid}")
    private String email;

    public String getEmail() {
        return email;
    }

    public void setEmail(final String email) {
        this.email = email;
    }
}
