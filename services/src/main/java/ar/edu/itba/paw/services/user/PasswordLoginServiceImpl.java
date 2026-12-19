package ar.edu.itba.paw.services.user;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import ar.edu.itba.paw.models.domain.user.User;

@Service
public class PasswordLoginServiceImpl implements PasswordLoginService {

    private final PasswordEncoder passwordEncoder;
    private final OtpAttemptLimiter otpAttemptLimiter;

    @Autowired
    public PasswordLoginServiceImpl(final PasswordEncoder passwordEncoder, final OtpAttemptLimiter otpAttemptLimiter) {
        this.passwordEncoder = passwordEncoder;
        this.otpAttemptLimiter = otpAttemptLimiter;
    }

    /** Deliberately NOT {@code @Transactional}: the attempt commits before the password is compared. */
    @Override
    public boolean matchesPassword(final User user, final String rawPassword) {
        final String hash = user.getPasswordHash()
                .orElseThrow(() -> new IllegalArgumentException("The account has no password"));
        otpAttemptLimiter.registerLoginAttempt(user.getEmail());
        final boolean ok = passwordEncoder.matches(rawPassword, hash);
        if (ok) {
            otpAttemptLimiter.clear(OtpAttemptLimiter.loginKey(user.getEmail()));
        }
        return ok;
    }
}
