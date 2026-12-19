package ar.edu.itba.paw.services.user;

import ar.edu.itba.paw.models.domain.user.User;

/** Password check of the sign-in, limited per account apart from the OTP codes. */
public interface PasswordLoginService {

    /**
     * Whether {@code rawPassword} is the password of {@code user}, who must have one. Counts an attempt
     * before comparing; a match clears the count.
     *
     * @throws ar.edu.itba.paw.exception.user.OtpAttemptsExceededException when the attempts ran out
     */
    boolean matchesPassword(User user, String rawPassword);
}
