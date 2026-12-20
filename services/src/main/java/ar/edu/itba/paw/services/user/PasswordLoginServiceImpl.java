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

    /**
     * Deliberately NOT {@code @Transactional}: the wrong attempt commits on its own, so no rollback discards it.
     * While the account has used up its wrong passwords no password is compared, the right one included.
     */
    @Override
    public boolean matchesPassword(final User user, final String rawPassword) {
        final String hash = user.getPasswordHash()
                .orElseThrow(() -> new IllegalArgumentException("The account has no password"));
        otpAttemptLimiter.requireLoginAllowed(user.getEmail());
        if (passwordEncoder.matches(rawPassword, hash)) {
            otpAttemptLimiter.clear(OtpAttemptLimiter.loginKey(user.getEmail()));
            return true;
        }
        otpAttemptLimiter.registerLoginAttempt(user.getEmail());
        return false;
    }
}
