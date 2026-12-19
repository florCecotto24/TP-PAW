package ar.edu.itba.paw.services.user;

import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.models.domain.user.OtpAttemptWindow;
import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

/** Separate bean so each try of {@link OtpAttemptLimiter} gets its own transaction from the Spring proxy. */
@Component
public class OtpFailureRecorder {

    private final OtpAttemptWindowDao otpAttemptWindowDao;

    @Autowired
    public OtpFailureRecorder(final OtpAttemptWindowDao otpAttemptWindowDao) {
        this.otpAttemptWindowDao = otpAttemptWindowDao;
    }

    /** @return the window, with this attempt counted */
    @Transactional
    public OtpAttemptWindow record(final String emailKey, final Instant now, final Duration lockoutWindow) {
        return otpAttemptWindowDao.registerFailure(emailKey, now, lockoutWindow);
    }
}
