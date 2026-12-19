package ar.edu.itba.paw.services.user;

import ar.edu.itba.paw.models.domain.user.User;

/** Password check of the sign-in; the wrong ones are limited per account, apart from the OTP codes. */
public interface PasswordLoginService {

    /**
     * Whether {@code rawPassword} is the password of {@code user}, who must have one. The right one always
     * matches and clears the count, so a stranger cannot lock the owner out; only a wrong one counts.
     *
     * @throws ar.edu.itba.paw.exception.user.OtpAttemptsExceededException for a wrong password past the limit
     */
    boolean matchesPassword(User user, String rawPassword);
}
