package ar.edu.itba.paw.webapp.form.user;

import javax.validation.constraints.Null;

/** The other filters of {@code GET /users?email=}: the lookup by email takes none of them. */
public final class UserEmailLookupForm {

    @Null(message = "{validation.userList.filter.withEmail}")
    private Boolean blocked;

    @Null(message = "{validation.userList.filter.withEmail}")
    private String role;

    @Null(message = "{validation.userList.filter.withEmail}")
    private String q;

    public static UserEmailLookupForm of(final Boolean blocked, final String role, final String q) {
        final UserEmailLookupForm form = new UserEmailLookupForm();
        form.blocked = blocked;
        form.role = role;
        form.q = q;
        return form;
    }
}
