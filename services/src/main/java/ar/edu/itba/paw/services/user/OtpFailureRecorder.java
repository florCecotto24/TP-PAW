package ar.edu.itba.paw.services.user;

import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.persistence.user.OtpAttemptWindowDao;

/** Separate bean so the Spring proxy opens a new transaction per try of {@link OtpAttemptLimiter}. */
@Component
public class OtpFailureRecorder {

    private final OtpAttemptWindowDao otpAttemptWindowDao;

    @Autowired
    public OtpFailureRecorder(final OtpAttemptWindowDao otpAttemptWindowDao) {
        this.otpAttemptWindowDao = otpAttemptWindowDao;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(final String emailKey, final Instant now, final Duration lockoutWindow) {
        otpAttemptWindowDao.registerFailure(emailKey, now, lockoutWindow);
    }
}
