package ar.edu.itba.paw.services.user;

import ar.edu.itba.paw.models.domain.user.User;

/** Password check of the sign-in; the wrong ones are limited per account, apart from the OTP codes. */
public interface PasswordLoginService {

    /**
     * Whether {@code rawPassword} is the password of {@code user}, who must have one. A wrong one counts and the
     * right one clears the count. Past the limit no password is compared, the right one included, until the
     * window ends or the password is reset.
     *
     * @throws ar.edu.itba.paw.exception.user.OtpAttemptsExceededException for any password past the limit
     */
    boolean matchesPassword(User user, String rawPassword);
}
